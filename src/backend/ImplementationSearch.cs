using System.Text.Json;
using JetBrains.Application.Parts;
using JetBrains.Application.Progress;
using JetBrains.Application.Threading;
using JetBrains.Lifetimes;
using JetBrains.ProjectModel;
using JetBrains.Rd.Base;
using JetBrains.Rd.Impl;
using JetBrains.Rd.Tasks;
using JetBrains.ReSharper.Feature.Services.Protocol;
using JetBrains.ReSharper.Psi;
using JetBrains.ReSharper.Psi.Caches;
using JetBrains.ReSharper.Psi.Search;
using JetBrains.ReSharper.Psi.Tree;

namespace ProtoImplementation;

[SolutionComponent(Instantiation.ContainerAsyncPrimaryThread)]
public sealed class ImplementationSearch
{
    public ImplementationSearch(ISolution solution, IShellLocks locks)
    {
        if (!solution.HasProtocolSolution())
        {
            return;
        }

        var model = solution.GetProtocolSolution()
            .GetOrCreateExtension(ImplementationModel.ExtensionName, () => new ImplementationModel());

        RegisterSearch<SearchQuery, Target>(model.Search, "Find gRPC implementation",
            (_, query) => FindTargets(solution, query));
        RegisterSearch<UsageQuery, Occurrence>(model.FindUsages, "Find C# protobuf usages",
            (lifetime, query) => UsageSearch.Find(solution, lifetime, query));

        void RegisterSearch<TQuery, TResult>(RdCall<string, string> call, string title,
            Func<Lifetime, TQuery, TResult[]> search) where TQuery : class
        {
            call.SetAsync((lifetime, request) =>
            {
                var result = new TaskCompletionSource<string>(TaskCreationOptions.RunContinuationsAsynchronously);
                lifetime.OnTermination(() => result.TrySetCanceled());
                locks.ExecuteOrQueueReadLock(lifetime, title, () =>
                {
                    try
                    {
                        var query = JsonSerializer.Deserialize<TQuery>(request);
                        result.TrySetResult(query is null ? "[]" : JsonSerializer.Serialize(search(lifetime, query)));
                    }
                    catch (Exception exception)
                    {
                        result.TrySetException(exception);
                    }
                });
                return result.Task;
            });
        }
    }

    private static Target[] FindTargets(ISolution solution, SearchQuery query)
    {
        var services = solution.GetPsiServices();
        var scope = services.Symbols.GetSymbolScope(LibrarySymbolScope.REFERENCED, true);
        var baseName = query.ServiceName + "Base";
        var outerName = string.IsNullOrEmpty(query.Namespace)
            ? query.ServiceName
            : query.Namespace + "." + query.ServiceName;
        var baseTypes = scope.GetTypeElementsByCLRName(outerName + "+" + baseName).OfType<IClass>();

        var targets = new List<Target>();
        foreach (var baseType in baseTypes)
        {
            var baseMethods = string.IsNullOrEmpty(query.MethodName)
                ? []
                : baseType.Methods.Where(method => method.ShortName == query.MethodName).ToArray();
            if (!string.IsNullOrEmpty(query.MethodName) && baseMethods.Length == 0)
            {
                continue;
            }

            var consumer = new FindResultConsumer<IClass>(
                result => (result as FindResultDeclaredElement)?.DeclaredElement as IClass,
                implementation =>
                {
                    if (baseMethods.Length == 0 && !implementation.IsAbstract)
                    {
                        AddTargets(implementation, targets);
                    }
                    else if (baseMethods.Length > 0)
                    {
                        foreach (var method in implementation.Methods.Where(method =>
                                     method.ShortName == query.MethodName && method.IsOverride && !method.IsAbstract &&
                                     method.GetAllSuperMembers().Any(super => baseMethods.Contains(super.Element))))
                        {
                            AddTargets(method, targets);
                        }
                    }

                    return FindExecution.Continue;
                });
            services.SingleThreadedFinder.FindInheritors(baseType,
                services.SearchDomainFactory.CreateSearchDomain(solution, includeLibraries: false),
                consumer, NullProgressIndicator.Create());
        }

        return targets.DistinctBy(target => (target.Path, target.Offset))
            .OrderBy(target => target.Label, StringComparer.Ordinal)
            .ThenBy(target => target.Path, StringComparer.Ordinal)
            .ToArray();
    }

    private static void AddTargets(IDeclaredElement element, List<Target> targets)
    {
        foreach (var declaration in element.GetDeclarations())
        {
            var nameRange = declaration.GetNameRange();
            var file = declaration.GetSourceFile();
            if (file is null || !nameRange.IsValid())
            {
                continue;
            }

            var documentRange = declaration.GetContainingFile().GetDocumentRange(nameRange);
            if (documentRange.IsValid())
            {
                var type = element as ITypeElement ?? (element as ITypeMember)?.GetContainingType();
                var label = type is not null && element is IMethod
                    ? type.ShortName + "." + element.ShortName
                    : element.ShortName;
                targets.Add(new Target(file.GetLocation().FullPath, documentRange.TextRange.StartOffset, label));
            }
        }
    }

    private sealed record SearchQuery(string Namespace, string ServiceName, string? MethodName);
    private sealed record Target(string Path, int Offset, string Label);
}
