package com.example.lwsdriver

import kotlin.system.exitProcess
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** A client that fails in every way the runner has to outlive (driver/kit-tests/README.md). */
class StubAdapter : LwsDriverAdapter {

    override val client = ClientInfo("A failing client (Kotlin)", "0.0.0")

    override val auth = setOf("none")

    override fun configure(args: JsonObject): JsonObject {
        Thread { Thread.sleep(600_000) }.start()
        return JsonObject(emptyMap())
    }

    override fun read(args: JsonObject): JsonObject {
        println("stray println")
        System.out.printf("stray %s%n", "printf")
        return buildJsonObject {
            putJsonObject("metadata") {
                put("url", args.getValue("url"))
                put("status", 200)
            }
            put("notModified", false)
            putJsonObject("body") { put("text", args.getValue("accept")) }
            putJsonArray("strays") {
                add("stray println")
                add("stray printf")
            }
        }
    }

    override fun search(args: JsonObject): JsonObject {
        Thread { error("in a thread of the client's") }.start()
        return buildJsonObject {
            putJsonArray("items") {}
            put("truncated", false)
        }
    }

    override fun head(args: JsonObject): JsonObject = TODO("the client does not have it yet")

    override fun create(args: JsonObject): JsonObject =
        throw AdapterError("NotFoundException", 404, "the client's own name for it")

    override fun update(args: JsonObject): JsonObject = throw AdapterError.http(0, "no response")

    override fun patch(args: JsonObject) = JsonObject(mapOf("size" to JsonPrimitive(Double.NaN)))

    override fun listContainer(args: JsonObject): JsonObject {
        require(args.isEmpty()) { "the client's own check of an argument" }
        return args
    }

    override fun grantAccess(args: JsonObject): JsonObject = throw AdapterError.http(
        403,
        "Forbidden",
        buildJsonObject {
            put("type", "about:blank")
            put("title", "Forbidden")
            put("detail", JsonNull)
        },
    )

    override fun getAccessGrant(args: JsonObject) = buildJsonObject {
        putJsonObject("document") {
            put("id", args.getValue("url"))
            put("expires", JsonNull)
            putJsonArray("access") { add(buildJsonObject { put("action", JsonNull) }) }
        }
    }

    override fun delete(args: JsonObject) = JsonObject(emptyMap())
}

fun main() {
    AdapterRunner.serve(StubAdapter())
    exitProcess(0)
}
