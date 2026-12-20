package io.github.abakumovoleg.proto.navigator;

import com.google.gson.Gson;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.util.ui.UIUtil;
import com.jetbrains.rider.projectView.SolutionHostExtensionsKt;
import kotlin.Unit;
import kotlin.jvm.JvmClassMappingKt;
import com.jetbrains.rd.util.lifetime.LifetimeStatus;

import javax.swing.Timer;
import java.util.Arrays;
import java.util.List;

final class ImplementationNavigation {
    private static final String TITLE = "Go to Implementation";
    private static final Logger LOG = Logger.getInstance(ImplementationNavigation.class);
    private static final Gson JSON = new Gson();

    private ImplementationNavigation() {}

    static boolean supports(AnActionEvent event) {
        return event.getProject() != null && selection(event) != null;
    }

    static boolean tryNavigate(AnActionEvent event) {
        var project = event.getProject();
        var editor = event.getData(CommonDataKeys.EDITOR);
        var query = selection(event);
        if (project == null || editor == null || query == null) {
            return false;
        }

        var solution = SolutionHostExtensionsKt.getSolution(project);
        if (solution == null || !Boolean.TRUE.equals(solution.isLoaded().getValueOrNull())) {
            showStatus(project, "Wait for the Rider solution to finish loading.");
            return true;
        }

        var protocol = solution.getProtocol();
        if (protocol == null) {
            showStatus(project, "The Rider backend is unavailable.");
            return true;
        }

        protocol.getScheduler().queue(() -> {
            var model = solution.getOrCreateExtension(
                    ImplementationModel.EXTENSION_NAME,
                    JvmClassMappingKt.getKotlinClass(ImplementationModel.class),
                    ImplementationModel::new);
            var request = protocol.getLifetime().createNested();
            var timeout = new Timer(12_000, ignored -> {
                if (request.getStatus() == LifetimeStatus.Alive) {
                    request.terminate(false);
                    showStatus(project, "The gRPC implementation lookup timed out.");
                }
            });
            timeout.setRepeats(false);
            timeout.start();

            model.search.start(request, JSON.toJson(query)).getResult().advise(request, result -> {
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (request.getStatus() != LifetimeStatus.Alive) {
                        return;
                    }

                    timeout.stop();
                    request.terminate(false);
                    if (!project.isDisposed()) {
                        try {
                            showTargets(project, editor, Arrays.asList(JSON.fromJson(result.unwrap(), Target[].class)));
                        } catch (RuntimeException exception) {
                            LOG.warn("gRPC implementation lookup failed", exception);
                            showStatus(project, "Rider could not look up the gRPC implementation.");
                        }
                    }
                });
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });
        return true;
    }

    private static ProtoSelection selection(AnActionEvent event) {
        var editor = event.getData(CommonDataKeys.EDITOR);
        var file = event.getData(CommonDataKeys.PSI_FILE);
        return editor == null ? null : ProtoSelection.at(file, editor.getCaretModel().getOffset());
    }

    private static void showTargets(Project project, Editor editor, List<Target> targets) {
        if (targets.isEmpty()) {
            showStatus(project, "No C# gRPC implementation was found in the loaded solution.");
        } else if (targets.size() == 1) {
            navigate(project, targets.getFirst());
        } else {
            var popup = JBPopupFactory.getInstance().createPopupChooserBuilder(targets)
                    .setTitle(TITLE)
                    .setItemChosenCallback(target -> navigate(project, target))
                    .createPopup();
            if (editor.isDisposed()) {
                popup.showCenteredInCurrentWindow(project);
            } else {
                popup.showInBestPositionFor(editor);
            }
        }
    }

    private static void navigate(Project project, Target target) {
        var file = LocalFileSystem.getInstance().findFileByPath(target.Path());
        if (file == null || !file.isValid()) {
            showStatus(project, "The implementation file is no longer available.");
            return;
        }
        new OpenFileDescriptor(project, file, target.Offset()).navigate(true);
    }

    private static void showStatus(Project project, String message) {
        if (!project.isDisposed()) {
            UIUtil.invokeLaterIfNeeded(() -> {
                if (!project.isDisposed()) {
                    Messages.showInfoMessage(project, message, TITLE);
                }
            });
        }
    }

    private record Target(String Path, int Offset, String Label) {
        @Override public String toString() {
            return Label + "  —  " + Path;
        }
    }
}
