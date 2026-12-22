import Foundation
import LwsDriver

/// A client that fails in every way the runner has to outlive (driver/kit-tests/README.md).
final class StubAdapter: LwsDriverAdapter {

    let client = ClientInfo(name: "A failing client (Swift)", version: "0.0.0")

    let auth: Set<String> = ["none"]

    let operations: Set<DriverOperation> = [.read, .search, .head, .create, .update, .patch, .delete]

    func configure(_ args: [String: Any]) async throws -> [String: Any] { [:] }

    func read(_ args: [String: Any]) async throws -> [String: Any] {
        print("stray print")
        FileHandle.standardOutput.write(Data("stray write\n".utf8))
        return [
            "metadata": ["url": args["url"] ?? "", "status": 200] as [String: Any],
            "notModified": false,
            "body": ["text": args["accept"] ?? ""],
            "strays": ["stray print", "stray write"],
        ]
    }

    func search(_ args: [String: Any]) async throws -> [String: Any] {
        Task { throw CancellationError() }
        return ["items": [Any](), "truncated": false]
    }

    func head(_ args: [String: Any]) async throws -> [String: Any] { throw CancellationError() }

    func create(_ args: [String: Any]) async throws -> [String: Any] {
        throw AdapterError(kind: "NotFoundError", status: 404, message: "the client's own name for it")
    }

    func update(_ args: [String: Any]) async throws -> [String: Any] { throw AdapterError.http(0, "no response") }

    func patch(_ args: [String: Any]) async throws -> [String: Any] { ["size": Double.nan] }

    func delete(_ args: [String: Any]) async throws -> [String: Any] { [:] }
}

await AdapterRunner.serve(StubAdapter())
exit(0)
