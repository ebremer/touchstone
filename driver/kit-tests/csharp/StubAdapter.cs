using System.Text.Json.Nodes;

namespace Example.LwsDriver;

/// <summary>A client that fails in every way the runner has to outlive (driver/kit-tests/README.md).</summary>
public sealed class StubAdapter : ILwsDriverAdapter
{
    public ClientInfo Client => new("A failing client (C#)", "0.0.0");

    public IReadOnlyCollection<string> Auth => ["none"];

    public Task<JsonObject> ConfigureAsync(JsonObject args)
    {
        new Thread(() => Thread.Sleep(600_000)).Start();
        return Task.FromResult(new JsonObject());
    }

    public Task<JsonObject> ReadAsync(JsonObject args)
    {
        Console.WriteLine("stray WriteLine");
        Console.Out.Write("stray {0}\n", "Write");
        return Task.FromResult(new JsonObject
        {
            ["metadata"] = new JsonObject { ["url"] = args["url"]!.DeepClone(), ["status"] = 200 },
            ["notModified"] = false,
            ["body"] = new JsonObject { ["text"] = args["accept"]!.DeepClone() },
            ["strays"] = new JsonArray("stray WriteLine", "stray Write"),
        });
    }

    public Task<JsonObject> SearchAsync(JsonObject args)
    {
        _ = Task.Run(() => throw new InvalidOperationException("in a task the client left floating"));
        return Task.FromResult(new JsonObject { ["items"] = new JsonArray(), ["truncated"] = false });
    }

    public Task<JsonObject> HeadAsync(JsonObject args) => throw new OperationCanceledException("the client gave up");

    public Task<JsonObject> CreateAsync(JsonObject args) =>
        throw new AdapterException("NotFoundException", 404, "the client's own name for it");

    public Task<JsonObject> UpdateAsync(JsonObject args) => throw AdapterException.Http(0, "no response");

    public Task<JsonObject> PatchAsync(JsonObject args) =>
        Task.FromResult(new JsonObject { ["size"] = double.NaN });

    public Task<JsonObject> ListContainerAsync(JsonObject args) =>
        throw new ArgumentException("the client's own check of an argument");

    public Task<JsonObject> GrantAccessAsync(JsonObject args) => throw new AdapterException("http", 403, "Forbidden")
    {
        Problem = new JsonObject { ["type"] = "about:blank", ["title"] = "Forbidden", ["detail"] = null },
    };

    public Task<JsonObject> GetAccessGrantAsync(JsonObject args) => Task.FromResult(new JsonObject
    {
        ["document"] = new JsonObject
        {
            ["id"] = args["url"]!.DeepClone(),
            ["expires"] = null,
            ["access"] = new JsonArray(new JsonObject { ["action"] = null }),
        },
    });

    public Task<JsonObject> DeleteAsync(JsonObject args) => Task.FromResult<JsonObject>(null!);

    public static async Task Main() => Environment.Exit(await AdapterRunner.RunAsync(new StubAdapter()));
}
