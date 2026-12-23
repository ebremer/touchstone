package com.example.lwsdriver

import kotlinx.serialization.json.JsonObject

/**
 * An operation's outcome that is not a result (driver/PROTOCOL.md section 4.2): it is reported to the
 * driver, and the adapter keeps running. A 409 from deleting a non-empty container is exactly what a
 * drive may be looking for.
 *
 * @property kind http, authentication, protocol, verification, transport, invalidArguments,
 *   unsupported or internal
 * @property status the HTTP status of the response that caused it, or null; required for http
 * @property problem the RFC 9457 problem details object the response carried, or null
 */
class AdapterError(
    val kind: String,
    val status: Int?,
    message: String,
    @Transient val problem: JsonObject? = null,
) : Exception(message) {

    companion object {
        /** A response with a status the operation does not succeed with. */
        fun http(status: Int, message: String, problem: JsonObject? = null) =
            AdapterError("http", status, message, problem)

        /** The operation, or an argument it was given, is not available in this client. */
        fun unsupported(what: String) = AdapterError("unsupported", null, "$what is not available in this client")

        /** The request's arguments are missing or malformed. */
        fun invalidArguments(message: String) = AdapterError("invalidArguments", null, message)

        /** No response: connection refused, TLS failure, timeout. */
        fun transport(message: String) = AdapterError("transport", null, message)
    }
}
