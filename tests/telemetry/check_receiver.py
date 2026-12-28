"""Static fixture test of the HA Jinja guard, NOT an actual HA runtime test.
Run with PyYAML and Jinja2 installed in a development environment."""
from pathlib import Path
from datetime import datetime, timezone
from types import SimpleNamespace
import re
import yaml
import jinja2

class Loader(yaml.SafeLoader): pass
Loader.add_constructor("!secret", lambda loader, node: loader.construct_scalar(node))
root = Path(__file__).resolve().parents[2]
package = yaml.load((root / "examples/home-assistant/hena_android_telemetry.yaml").read_text(), Loader=Loader)
guard = package["template"][0]["conditions"][0]["value_template"]
env = jinja2.Environment()
env.filters["regex_match"] = lambda value, pattern: bool(re.match(pattern, value))
now = datetime(2026, 1, 1, tzinfo=timezone.utc)
t = int(now.timestamp() * 1000)
session = "aaaaaaaa-aaaa-4aaa-aaaa-aaaaaaaaaaaa"
payload = dict(schema="game-stream.telemetry.v1",source="hena-android",event="sample",session_id=session,
               sequence=2,observed_at_ms=t,covered_ms=15000,span_ms=15000,metrics={"received_fps":59.7})
def run(j, old=None):
    old = old or {}
    return env.from_string(guard).render(trigger=SimpleNamespace(json=j), now=lambda:now,
        as_timestamp=lambda d:d.timestamp(),state_attr=lambda name,attr:old.get(attr)).strip() == "True"
assert run(payload)
assert not run(None)
assert not run(dict(payload,source="other"))
assert not run(dict(payload,event="partial"))
assert not run(dict(payload,observed_at_ms=t-121000))
assert not run(dict(payload,sequence=True))
assert not run(dict(payload,covered_ms=16000))
assert not run(dict(payload,metrics=["malformed"]))
assert not run(dict(payload,session_id="fake"))
assert not run(payload,{"event":"sample","session_id":session,"sequence":2,"observed_at_ms":t})
assert run(dict(payload,sequence=3),{"event":"sample","session_id":session,"sequence":2,"observed_at_ms":t})
assert not run(dict(payload,sequence=4),{"event":"end","session_id":session,"sequence":3,"observed_at_ms":t})
assert not run(dict(payload,event="end",session_id="bbbbbbbb-bbbb-4bbb-bbbb-bbbbbbbbbbbb"),
               {"event":"sample","session_id":session,"sequence":1,"observed_at_ms":t-1000})
assert run(dict(payload,session_id="bbbbbbbb-bbbb-4bbb-bbbb-bbbbbbbbbbbb"),
           {"event":"sample","session_id":session,"sequence":10,"observed_at_ms":t-1000})
attrs = package["template"][0]["sensor"][0]["attributes"]
received = env.from_string(attrs["received_fps"])
assert received.render(trigger=SimpleNamespace(json=payload)).strip() == "59.7"
assert received.render(trigger=SimpleNamespace(json=dict(payload,metrics={"received_fps":True}))).strip() == "None"
assert received.render(trigger=SimpleNamespace(json=dict(payload,metrics={"received_fps":float("inf")}))).strip() == "None"
assert received.render(trigger=SimpleNamespace(json=dict(payload,metrics={"received_fps":99999}))).strip() == "None"
print("PASS: 18 receiver guard and metric validation fixtures (Jinja simulation, not HA runtime).")
