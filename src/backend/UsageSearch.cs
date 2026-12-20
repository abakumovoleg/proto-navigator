using System.Text;
using JetBrains.Application.Progress;
using JetBrains.Lifetimes;
using JetBrains.ProjectModel;
using JetBrains.ReSharper.Psi;
using JetBrains.ReSharper.Psi.Caches;
using JetBrains.ReSharper.Psi.GeneratedCode;
using JetBrains.ReSharper.Psi.Resolve;
using JetBrains.ReSharper.Psi.Search;
using JetBrains.ReSharper.Psi.Tree;

namespace ProtoImplementation;

internal static class UsageSearch
{
    private static readonly HashSet<string> ReservedPropertyNames = new(StringComparer.Ordinal)
    {
        "Types", "Descriptor", "Equals", "ToString", "GetHashCode", "WriteTo",
        "Clone", "CalculateSize", "MergeFrom", "OnConstruction", "Parser"
    };

    public static Occurrence[] Find(ISolution solution, Lifetime lifetime, UsageQuery query)
    {
        var services = solution.GetPsiServices();
        var symbols = services.Symbols.GetSymbolScope(LibrarySymbolScope.REFERENCED, true);
        var targets = new HashSet<IDeclaredElement>();
        foreach (var message in symbols.GetTypeElementsByCLRName(query.ClrName).OfType<IClass>())
        {
            if (!message.GetSuperTypes().Any(type =>
                    type.GetClrName().FullName == "Google.Protobuf.IMessage`1"))
            {
                continue;
            }

            if (query.FieldName is null)
            {
                targets.Add(message);
                targets.UnionWith(message.Constructors);
                continue;
            }

            var propertyName = GetPropertyName(query.FieldName, message.ShortName);
            targets.UnionWith(message.Properties.Where(property => !property.IsStatic && property.ShortName == propertyName));
        }

        if (targets.Count == 0)
        {
            return [];
        }

        var occurrences = new HashSet<Occurrence>();
        var generatedFiles = GeneratedFilesCache.GetInstance(solution);
        var consumer = new FindResultConsumer<IReference>(
            result => (result as IFindResultReference)?.Reference,
            reference =>
            {
                if (!lifetime.IsAlive)
                {
                    return FindExecution.Stop;
                }

                var node = reference.GetTreeNode();
                var source = node.GetSourceFile();
                if (source is null)
                {
                    return FindExecution.Continue;
                }

                var path = source.GetLocation().FullPath;
                if (!path.EndsWith(".cs", StringComparison.OrdinalIgnoreCase) ||
                    path.Replace('\\', '/').Contains("/vendor.protogen/", StringComparison.OrdinalIgnoreCase) ||
                    generatedFiles.IsGeneratedFile(source) ||
                    GeneratedUtils.IsElementInGeneratedFileOrRegion(node))
                {
                    return FindExecution.Continue;
                }

                var range = node.GetContainingFile()?.GetDocumentRange(reference.GetTreeTextRange());
                if (range is { } documentRange && documentRange.IsValid())
                {
                    occurrences.Add(new Occurrence(path, documentRange.TextRange.StartOffset, documentRange.TextRange.EndOffset));
                }

                return FindExecution.Continue;
            });
        using var progress = new UsageProgress(lifetime);
        services.SingleThreadedFinder.FindReferences(targets,
            services.SearchDomainFactory.CreateSearchDomain(solution, includeLibraries: false), consumer, progress);
        return occurrences.ToArray();
    }

    private static string GetPropertyName(string fieldName, string messageName)
    {
        // Follow the protoc C# generator's casing and member-name rules.
        var name = new StringBuilder(fieldName.Length);
        var capitalize = true;
        foreach (var character in fieldName)
        {
            if (character == '_')
            {
                capitalize = true;
                continue;
            }

            name.Append(capitalize ? char.ToUpperInvariant(character) : character);
            capitalize = char.IsAsciiDigit(character);
        }

        var propertyName = name.ToString();
        return propertyName == messageName || ReservedPropertyNames.Contains(propertyName)
            ? propertyName + "_"
            : propertyName;
    }

    private sealed class UsageProgress(Lifetime lifetime) : ProgressIndicatorBase
    {
        public override bool IsCanceled => !lifetime.IsAlive || base.IsCanceled;
    }
}

internal sealed record UsageQuery(string ClrName, string? FieldName);
internal sealed record Occurrence(string Path, int Start, int End);
