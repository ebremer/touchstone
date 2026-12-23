// A client that fails in every way the runner has to outlive (driver/kit-tests/README.md).

import { AdapterError, LwsDriverAdapter } from "./lws-driver-adapter.mjs";
import { serve } from "./adapter-runner.mjs";

class StubAdapter extends LwsDriverAdapter {
  clientInfo() {
    return { name: "A failing client (JavaScript)", version: "0.0.0" };
  }

  authKinds() {
    return ["none"];
  }

  configure() {
    setInterval(() => {}, 1000);
  }

  read(args) {
    console.log("stray log");
    console.info("stray info");
    console.dir("stray dir");
    return {
      metadata: { url: args.url, status: 200, etag: undefined },
      notModified: false,
      body: { text: args.accept },
      strays: ["stray log", "stray info", "stray dir"],
    };
  }

  async search() {
    Promise.reject(new Error("a promise the client left floating"));
    setTimeout(() => {
      throw new Error("in a callback of the client's");
    }, 0);
    await new Promise((resolve) => setTimeout(resolve, 50));
    return { items: [], truncated: false };
  }

  async head() {
    throw undefined;
  }

  create() {
    throw new AdapterError("NotFoundError", "the client's own name for it", 404);
  }

  update() {
    throw AdapterError.http(0, "no response");
  }

  patch() {
    return { size: 1n };
  }

  listContainer() {
    throw new RangeError("the client's own check of an argument");
  }

  grantAccess() {
    throw AdapterError.http(403, "Forbidden", { type: "about:blank", title: "Forbidden", detail: null });
  }

  getAccessGrant(args) {
    return { document: { id: args.url, expires: null, access: [{ action: null }] } };
  }

  delete() {
    return null;
  }
}

serve(new StubAdapter());
