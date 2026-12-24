#include "lwsdriver/adapter_runner.hpp"

#include <cstdio>
#include <exception>
#include <iostream>
#include <map>
#include <optional>
#include <set>
#include <stdexcept>
#include <streambuf>
#include <string>
#include <typeinfo>

#ifdef _WIN32
#include <fcntl.h>
#include <io.h>
#else
#include <unistd.h>
#endif

namespace lwsdriver {
namespace {

/// Protocol messages keep their members in the order written, for a readable log.
using OrderedJson = nlohmann::ordered_json;

constexpr auto kReplace = Json::error_handler_t::replace;

/// The arguments of each operation. An argument it lacks is unsupported (section 8), unless it is null,
/// which is absent (section 4).
const std::map<std::string, std::set<std::string>>& arguments() {
    static const std::map<std::string, std::set<std::string>> table = {
        {"configure", {"auth", "userAgent", "timeoutSeconds"}},
        {"discover_storage", {"url"}},
        {"head", {"url"}},
        {"read", {"url", "accept", "ifNoneMatch", "rangeStart", "rangeEnd"}},
        {"list_container", {"url", "limit"}},
        {"create", {"container", "body", "contentType", "slug", "types", "links"}},
        {"create_container", {"parent", "slug"}},
        {"update", {"url", "body", "contentType", "ifMatch", "ifNoneMatch", "links"}},
        {"patch", {"url", "patch", "ifMatch"}},
        {"delete", {"url", "recursive", "ifMatch"}},
        {"read_linkset", {"url"}},
        {"update_linkset", {"linksetUrl", "linkset", "ifMatch"}},
        {"patch_linkset", {"linksetUrl", "patch", "ifMatch"}},
        {"move", {"url", "destination", "ifMatch"}},
        {"request_access", {"serviceUrl", "request"}},
        {"get_access_request", {"url"}},
        {"list_access_requests", {"serviceUrl", "limit"}},
        {"cancel_access_request", {"url"}},
        {"grant_access", {"serviceUrl", "grant"}},
        {"get_access_grant", {"url"}},
        {"list_access_grants", {"serviceUrl", "limit"}},
        {"revoke_access_grant", {"url"}},
        {"subscribe", {"serviceUrl", "topics", "inbox", "expires"}},
        {"list_subscriptions", {"serviceUrl", "limit"}},
        {"get_subscription", {"url"}},
        {"unsubscribe", {"url"}},
        {"verify_notification", {"method", "url", "headers", "bodyBase64", "trustedStorages"}},
        {"list_types", {"serviceUrl", "limit"}},
        {"search", {"serviceUrl", "query", "limit"}},
    };
    return table;
}

/// The hello: the client, its authentication, and every operation the adapter implements.
std::string hello(const LwsDriverAdapter& adapter, const std::vector<Operation>& operations) {
    const ClientInfo info = adapter.client();
    OrderedJson client;
    client["name"] = info.name;
    if (info.version) client["version"] = *info.version;
    if (info.homepage) client["homepage"] = *info.homepage;
    OrderedJson auth = OrderedJson::array();
    for (const std::string& kind : adapter.auth()) auth.push_back(kind);
    OrderedJson ops = OrderedJson::array();
    for (const Operation& op : operations) {
        if (op.implemented) ops.push_back(op.name);
    }
    OrderedJson h;
    h["protocol"] = kProtocol;
    h["client"] = client;
    h["language"] = "cpp";
    h["auth"] = auth;
    h["operations"] = ops;
    OrderedJson message;
    message["hello"] = h;
    return message.dump(-1, ' ', false, kReplace);
}

/// A result that is not valid UTF-8 throws here, and is reported as internal.
std::string ok(const Json& id, const Json& result) {
    return "{\"id\":" + id.dump(-1, ' ', false, kReplace) + ",\"ok\":true,\"result\":" + result.dump() + "}";
}

std::string error(const Json& id, const std::string& kind, std::optional<int> status, const std::string& message,
                  const Json& problem = nullptr) {
    OrderedJson e;
    e["kind"] = kind;
    if (status) e["status"] = *status;
    e["message"] = message.empty() ? kind : message;
    if (problem.is_object()) e["problem"] = problem;
    return "{\"id\":" + id.dump(-1, ' ', false, kReplace) + ",\"ok\":false,\"error\":" + e.dump(-1, ' ', false, kReplace) + "}";
}

/// An error the adapter threw. One of an unknown kind, or with a status that is not an HTTP status, is a
/// bug in the adapter, and the driver would call the adapter broken for it: it becomes internal.
std::string error(const Json& id, const AdapterError& e) {
    static const std::set<std::string> kinds = {"http",      "authentication",   "protocol",    "verification",
                                                "transport", "invalidArguments", "unsupported", "internal"};
    std::string wrong;
    if (kinds.count(e.kind()) == 0) {
        wrong = e.kind() + " is not an error kind of " + kProtocol;
    } else if (!e.status()) {
        if (e.kind() == "http") wrong = "an http error has a status";
    } else if (*e.status() < 100 || *e.status() > 599) {
        wrong = std::to_string(*e.status()) + " is not an HTTP status";
    }
    if (wrong.empty()) return error(id, e.kind(), e.status(), e.what(), e.problem());
    wrong += std::string(": ") + e.what();
    std::cerr << "lwsdriver: " << wrong << std::endl;
    return error(id, "internal", std::nullopt, wrong);
}

/// Runs one operation and answers it: a result, or the error it ended with.
std::string respond(LwsDriverAdapter& adapter, const std::vector<Operation>& operations, const Json& id,
                    const std::string& op, const Json& args) {
    try {
        const Operation* call = nullptr;
        for (const Operation& o : operations) {
            if (op == o.name) call = &o;
        }
        if (call == nullptr) throw AdapterError::unsupported(op.empty() ? "an operation without a name" : op);
        for (const auto& [name, value] : args.items()) {
            // Refused, rather than ignored in silence.
            if (!value.is_null() && arguments().at(op).count(name) == 0) {
                throw AdapterError::unsupported("the argument " + name + " of " + op);
            }
        }
        Json result = (adapter.*(call->method))(args);
        if (result.is_null()) result = Json::object();
        if (!result.is_object()) throw std::logic_error("the result of " + op + " is not a JSON object");
        return ok(id, result);
    } catch (const AdapterError& e) {
        return error(id, e);
    } catch (const std::exception& e) {
        // A bug in the adapter or the client: report it, and keep running.
        std::cerr << "lwsdriver: " << op << ": " << typeid(e).name() << ": " << e.what() << std::endl;
        return error(id, "internal", std::nullopt, e.what());
    } catch (...) {
        std::cerr << "lwsdriver: " << op << ": an exception that is not a std::exception" << std::endl;
        return error(id, "internal", std::nullopt, "an exception that is not a std::exception");
    }
}

bool blank(const std::string& line) {
    return line.find_first_not_of(" \t\r") == std::string::npos;
}

/// One line, flushed. False when stdout broke: the driver is gone.
bool write(std::ostream& out, const std::string& line) {
    out << line << '\n';
    out.flush();
    return static_cast<bool>(out);
}

/// Writes a stream to a C file, and flushes the file when the stream is flushed.
class FileBuffer final : public std::streambuf {
public:
    explicit FileBuffer(std::FILE* file) : file_(file) {}

protected:
    int_type overflow(int_type c) override {
        if (traits_type::eq_int_type(c, traits_type::eof())) return traits_type::not_eof(c);
        return std::fputc(traits_type::to_char_type(c), file_) == EOF ? traits_type::eof() : c;
    }
    std::streamsize xsputn(const char* s, std::streamsize n) override {
        return static_cast<std::streamsize>(std::fwrite(s, 1, static_cast<std::size_t>(n), file_));
    }
    int sync() override { return std::fflush(file_) == 0 ? 0 : -1; }

private:
    std::FILE* file_;
};

/// Takes stdout for the protocol: returns the file behind it, and points stdout's file descriptor at
/// stderr, so that whatever else the process prints, with printf too, goes to the log. Null when it
/// could not.
std::FILE* take_stdout() {
#ifdef _WIN32
    // Text mode would turn "\n" into "\r\n".
    _setmode(_fileno(stdin), _O_BINARY);
    _setmode(_fileno(stdout), _O_BINARY);
    const int fd = _dup(_fileno(stdout));
    if (fd < 0 || _dup2(_fileno(stderr), _fileno(stdout)) != 0) return nullptr;
    return _fdopen(fd, "wb");
#else
    const int fd = dup(STDOUT_FILENO);
    if (fd < 0 || dup2(STDERR_FILENO, STDOUT_FILENO) < 0) return nullptr;
    return fdopen(fd, "wb");
#endif
}

}  // namespace

int serve(LwsDriverAdapter& adapter, const std::vector<Operation>& operations, std::istream& in, std::ostream& out) {
    std::string greeting;
    try {
        greeting = hello(adapter, operations);
    } catch (const std::exception& e) {
        std::cerr << "lwsdriver: the hello: " << e.what() << std::endl;
        return 1;
    }
    if (!write(out, greeting)) return 1;
    std::string line;
    while (std::getline(in, line)) {
        if (blank(line)) continue;
        const Json request = Json::parse(line, nullptr, false);
        if (request.is_discarded() || !request.is_object()) {
            if (!write(out, error(nullptr, "invalidArguments", std::nullopt, "a request is a JSON object"))) return 1;
            continue;
        }
        const Json id = request.contains("id") ? request.at("id") : Json(nullptr);
        const Json* name = member(request, "op");
        const std::string op = name != nullptr && name->is_string() ? name->get<std::string>() : "";
        if (op == "shutdown") {
            write(out, ok(id, Json::object()));
            return 0;
        }
        const Json* given = member(request, "args");
        const Json args = given != nullptr && given->is_object() ? *given : Json::object();
        const std::string response = respond(adapter, operations, id, op, args);
        std::fflush(stdout);  // whatever the operation printed, to the log now
        if (!write(out, response)) return 1;
    }
    return 0;
}

int serve_stdio(LwsDriverAdapter& adapter, const std::vector<Operation>& operations) {
    std::FILE* const file = take_stdout();
    if (file == nullptr) {
        std::cerr << "lwsdriver: cannot take stdout for the protocol" << std::endl;
        return 1;
    }
    FileBuffer buffer(file);
    std::ostream protocol(&buffer);
    std::streambuf* const stdout_buffer = std::cout.rdbuf(std::cerr.rdbuf());  // unbuffered, as a log is
    const int status = serve(adapter, operations, std::cin, protocol);
    std::cout.rdbuf(stdout_buffer);
    std::fclose(file);
    return status;
}

}  // namespace lwsdriver
