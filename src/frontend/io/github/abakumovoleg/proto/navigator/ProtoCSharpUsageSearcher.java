package io.github.abakumovoleg.proto.navigator;

import com.google.gson.Gson;
import com.intellij.find.findUsages.CustomUsageSearcher;
import com.intellij.find.findUsages.FindUsagesOptions;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.util.ProgressIndicatorUtils;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.protobuf.lang.psi.PbField;
import com.intellij.protobuf.lang.psi.PbFile;
import com.intellij.protobuf.lang.psi.PbMessageDefinition;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiManager;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.usageView.UsageInfo;
import com.intellij.usages.Usage;
import com.intellij.usages.UsageInfo2UsageAdapter;
import com.intellij.util.Processor;
import com.jetbrains.rider.projectView.SolutionHostExtensionsKt;
import kotlin.Unit;
import kotlin.jvm.JvmClassMappingKt;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class ProtoCSharpUsageSearcher extends CustomUsageSearcher {
    private static final Logger LOG = Logger.getInstance(ProtoCSharpUsageSearcher.class);
    private static final Gson JSON = new Gson();

    @Override
    public void processElementUsages(
            @NotNull PsiElement element, @NotNull Processor<? super Usage> processor,
            @NotNull FindUsagesOptions options) {
        if (!(element instanceof PbMessageDefinition || element instanceof PbField)
                || !options.isUsages || !(options.searchScope instanceof GlobalSearchScope scope)) {
            return;
        }

        var query = ReadAction.computeBlocking(() -> queryFor(element));
        if (query == null) {
            return;
        }
        var project = scope.getProject();
        if (project == null) {
            project = ReadAction.computeBlocking(element::getProject);
        }
        var solution = SolutionHostExtensionsKt.getSolution(project);
        if (solution == null || !Boolean.TRUE.equals(solution.isLoaded().getValueOrNull())) {
            return;
        }
        var protocol = solution.getProtocol();
        if (protocol == null) {
            return;
        }

        var response = new CompletableFuture<Occurrence[]>();
        var request = protocol.getLifetime().createNested();
        request.onTermination(() -> response.complete(new Occurrence[0]));
        protocol.getScheduler().queue(() -> {
            if (response.isDone()) {
                return Unit.INSTANCE;
            }
            try {
                var model = solution.getOrCreateExtension(
                        ImplementationModel.EXTENSION_NAME,
                        JvmClassMappingKt.getKotlinClass(ImplementationModel.class), ImplementationModel::new);
                model.findUsages.start(request, JSON.toJson(query)).getResult().advise(request, result -> {
                    try {
                        response.complete(JSON.fromJson(result.unwrap(), Occurrence[].class));
                    } catch (RuntimeException exception) {
                        response.completeExceptionally(exception);
                    }
                    return Unit.INSTANCE;
                });
            } catch (RuntimeException exception) {
                response.completeExceptionally(exception);
            }
            return Unit.INSTANCE;
        });

        Occurrence[] occurrences;
        try {
            occurrences = ProgressIndicatorUtils.awaitWithCheckCanceled(response.orTimeout(60, TimeUnit.SECONDS));
        } catch (ProcessCanceledException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            LOG.warn("C# protobuf usage lookup failed", exception);
            return;
        } finally {
            request.terminate(false);
        }

        var psiManager = PsiManager.getInstance(project);
        for (var occurrence : occurrences) {
            ProgressManager.checkCanceled();
            var usage = ReadAction.computeBlocking(() -> usageAt(psiManager, scope, occurrence));
            if (usage != null && !processor.process(usage)) {
                break;
            }
        }
    }

    private static Query queryFor(PsiElement element) {
        if (!element.isValid() || !(element.getContainingFile() instanceof PbFile proto)) {
            return null;
        }
        String fieldName = null;
        PbMessageDefinition message;
        if (element instanceof PbField field) {
            fieldName = field.getName();
            if (field.isExtension() || fieldName == null) {
                return null;
            }
            message = PsiTreeUtil.getParentOfType(field, PbMessageDefinition.class);
        } else {
            message = (PbMessageDefinition) element;
        }

        var path = new ArrayDeque<String>();
        for (var type = message; type != null; type = PsiTreeUtil.getParentOfType(type, PbMessageDefinition.class)) {
            if (type.getName() == null) {
                return null;
            }
            path.addFirst(type.getName());
        }
        if (path.isEmpty()) {
            return null;
        }
        var namespace = ProtoSelection.namespace(proto);
        var clrName = String.join("+Types+", path);
        return new Query(namespace.isEmpty() ? clrName : namespace + "." + clrName, fieldName);
    }

    private static Usage usageAt(PsiManager psiManager, GlobalSearchScope scope, Occurrence occurrence) {
        var file = LocalFileSystem.getInstance().findFileByPath(occurrence.Path());
        if (file == null || !scope.contains(file)) {
            return null;
        }
        var psiFile = psiManager.findFile(file);
        if (psiFile == null || occurrence.Start() < 0 || occurrence.End() <= occurrence.Start()
                || occurrence.End() > psiFile.getTextLength()) {
            return null;
        }
        return new UsageInfo2UsageAdapter(new UsageInfo(psiFile, occurrence.Start(), occurrence.End()));
    }

    private record Query(String ClrName, String FieldName) {}
    private record Occurrence(String Path, int Start, int End) {}
}
