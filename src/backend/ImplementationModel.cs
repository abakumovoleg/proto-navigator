using JetBrains.Rd;
using JetBrains.Rd.Base;
using JetBrains.Rd.Tasks;
using JetBrains.Rd.Impl;
using JetBrains.Rd.Util;

namespace ProtoImplementation;

internal sealed class ImplementationModel : RdExtBase
{
    public const string ExtensionName = "protoImplementationNavigation";
    public readonly RdCall<string, string> Search = new(
        Serializers.ReadString!, Serializers.WriteString,
        Serializers.ReadString!, Serializers.WriteString);
    public readonly RdCall<string, string> FindUsages = new(
        Serializers.ReadString!, Serializers.WriteString,
        Serializers.ReadString!, Serializers.WriteString);

    public ImplementationModel()
    {
        BindableChildren.Add(new KeyValuePair<string, object>("search", Search));
        BindableChildren.Add(new KeyValuePair<string, object>("findUsages", FindUsages));
    }

    protected override Action<ISerializers> Register => _ => { };

    public override void Print(PrettyPrinter printer) => printer.Print(ExtensionName);
}
