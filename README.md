# proto-navigator

A JetBrains Rider plugin for navigating from Protocol Buffers declarations to C# implementations and usages.

## Install

1. Download the [plugin ZIP](dist/proto-navigator-0.2.6.zip) for Rider 2026.3. A [SHA-256 checksum](dist/proto-navigator-0.2.6.zip.sha256) is available alongside it.
2. In Rider, open **Settings → Plugins → ⚙ → Install Plugin from Disk…** and select the ZIP.
3. Restart Rider.

If you installed version 0.2.5 or earlier from a ZIP, uninstall it before installing 0.2.6. Rider treats the new plugin ID as a separate installation.

## Use

Place the caret on a declaration name in a `.proto` file and run the corresponding Rider action.

| Declaration | Rider action | Result |
| --- | --- | --- |
| Service | **Go to Implementation** | C# classes that inherit from the generated gRPC service base class |
| RPC | **Go to Implementation** | Overrides of the corresponding C# method |
| Message | **Find Usages** | References to the generated C# type and its constructors |
| Field | **Find Usages** | Reads and writes of the generated C# property |

Service navigation supports the standard C# gRPC generator used by `Grpc.Tools`. For example, it looks for subclasses of `Greeter.GreeterBase` for a service named `Greeter`. The plugin uses `option csharp_namespace` when present and derives the namespace from the proto package otherwise.

**Find Usages** keeps Rider’s proto results and adds C# references from the currently loaded solution. It filters out references in generated C# files and regions. For a shared contract, run the search in a solution that includes the C# producer or consumer.

## Build

The build script requires Python 3, the .NET 10 SDK, and a local installation of Rider 2026.3. On macOS it uses `/Applications/Rider.app/Contents` by default.

```sh
python3 build.py
```

The ZIP is written to `build/`. Use `--rider` to specify the `Contents` directory of another Rider installation.
