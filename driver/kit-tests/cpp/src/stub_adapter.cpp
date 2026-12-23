#include <cstdio>
#include <iostream>
#include <optional>
#include <set>
#include <stdexcept>
#include <string>

#include "lwsdriver/adapter_runner.hpp"

using lwsdriver::AdapterError;
using lwsdriver::ClientInfo;
using lwsdriver::Json;

/// A client that fails in every way the runner has to outlive (driver/kit-tests/README.md).
class StubAdapter final : public lwsdriver::LwsDriverAdapter {
public:
    ClientInfo client() const override { return {"A failing client (C++)", "0.0.0", std::nullopt}; }

    std::set<std::string> auth() const override { return {"none"}; }

    Json configure(const Json&) override { return nullptr; }

    Json read(const Json& args) override {
        std::printf("stray printf\n");
        std::cout << "stray cout" << std::endl;
        std::puts("stray puts");
        return {{"metadata", {{"url", args.at("url")}, {"status", 200}}},
                {"notModified", false},
                {"body", {{"text", args.at("accept")}}},
                {"strays", {"stray printf", "stray cout", "stray puts"}}};
    }

    Json search(const Json&) override { return Json::array({1, 2}); }

    Json head(const Json&) override { throw 42; }

    Json create(const Json&) override {
        throw AdapterError("NotFoundError", 404, "the client's own name for it");
    }

    Json update(const Json&) override { throw AdapterError::http(0, "no response"); }

    Json patch(const Json&) override { return {{"name", "\xff is not UTF-8"}}; }

    Json list_container(const Json&) override { throw std::invalid_argument("the client's own check of an argument"); }

    Json grant_access(const Json&) override {
        throw AdapterError::http(403, "Forbidden", {{"type", "about:blank"}, {"title", "Forbidden"}, {"detail", nullptr}});
    }

    Json get_access_grant(const Json& args) override {
        Json action = {{"action", nullptr}};
        return {{"document", {{"id", args.at("url")}, {"expires", nullptr}, {"access", Json::array({action})}}}};
    }

    Json delete_(const Json&) override { return nullptr; }
};

int main() {
    StubAdapter adapter;
    return lwsdriver::serve(adapter);
}
