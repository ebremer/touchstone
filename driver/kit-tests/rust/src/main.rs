//! A client that fails in every way the runner has to outlive (driver/kit-tests/README.md).

use std::process::ExitCode;

use lws_driver_adapter::{AdapterError, ClientInfo, ErrorKind, LwsDriverAdapter};
use serde_json::{Value, json};

struct StubAdapter;

impl LwsDriverAdapter for StubAdapter {
    fn client(&self) -> ClientInfo {
        ClientInfo::new("A failing client (Rust)")
    }

    fn auth(&self) -> &[&'static str] {
        &["none"]
    }

    fn operations(&self) -> &[&'static str] {
        &[
            "read", "search", "head", "create", "update", "patch", "delete",
        ]
    }

    fn configure(&mut self, _args: &Value) -> Result<Value, AdapterError> {
        Ok(Value::Null)
    }

    fn read(&mut self, args: &Value) -> Result<Value, AdapterError> {
        println!("stray println");
        print!("stray print without a newline");
        Ok(json!({
            "metadata": {"url": args["url"], "status": 200},
            "notModified": false,
            "body": {"text": args["accept"]},
            "strays": ["stray println", "stray print without a newline"],
        }))
    }

    fn search(&mut self, _args: &Value) -> Result<Value, AdapterError> {
        let outcome = std::thread::spawn(|| panic!("in a thread of the client's")).join();
        assert!(outcome.is_err());
        Ok(json!({"items": [], "truncated": false}))
    }

    fn head(&mut self, _args: &Value) -> Result<Value, AdapterError> {
        panic!("the client panics")
    }

    // ErrorKind has no other kinds: the compiler refuses what the other kits have to catch.
    fn create(&mut self, _args: &Value) -> Result<Value, AdapterError> {
        Err(AdapterError::new(ErrorKind::Http, None, "no status"))
    }

    fn update(&mut self, _args: &Value) -> Result<Value, AdapterError> {
        Err(AdapterError::http(0, "no response"))
    }

    fn patch(&mut self, _args: &Value) -> Result<Value, AdapterError> {
        Ok(json!(["not an object"]))
    }

    fn delete(&mut self, _args: &Value) -> Result<Value, AdapterError> {
        Ok(Value::Null)
    }
}

fn main() -> ExitCode {
    lws_driver_adapter::run(StubAdapter)
}
