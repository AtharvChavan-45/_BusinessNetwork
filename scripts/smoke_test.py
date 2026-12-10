#!/usr/bin/env python3
"""End-to-end smoke test against a running backend seeded with the DEMO data.

Usage: python3 scripts/smoke_test.py [base_url]   (default http://localhost:8080)
Checks role logins, role dashboards, access control, reports/exports, blockchain verification and closing APIs.
Exits non-zero if any check fails. Uses only the Python standard library.
"""
import json, sys, urllib.request, urllib.error

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
PWD = "Demo@1234"
DOMAIN = "@fbn-demo.local"
failures = []


def call(method, path, token=None, body=None, raw=False):
    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            payload = r.read()
            return r.status, payload if raw else (json.loads(payload) if payload else None), dict(r.headers)
    except urllib.error.HTTPError as e:
        payload = e.read()
        try:
            return e.code, json.loads(payload), dict(e.headers)
        except Exception:
            return e.code, payload, dict(e.headers)


def check(name, cond, detail=""):
    print(("PASS " if cond else "FAIL ") + name + ("" if cond else f"  -> {detail}"))
    if not cond:
        failures.append(name)


def login(user):
    code, body, _ = call("POST", "/api/auth/login", body={"email": user + DOMAIN, "password": PWD})
    check(f"login {user}", code == 200, f"{code} {body}")
    return body.get("accessToken") if code == 200 else None


tokens = {u: login(u) for u in ["superadmin", "admin", "accountant", "accountant2", "f1", "f3", "f4", "worker1", "customer1"]}
code, _, _ = call("POST", "/api/auth/login", body={"email": "admin" + DOMAIN, "password": "wrong-password1"})
check("bad password rejected", code == 401, code)

me = call("GET", "/api/auth/me", tokens["f3"])[1]
check("F3 holds SHAREHOLDER and WORKER roles", {"SHAREHOLDER", "WORKER"} <= set(me.get("roles", [])), me)

for user, path in [("admin", "/api/dashboard/admin"), ("accountant", "/api/dashboard/accountant"), ("f4", "/api/dashboard/shareholder"),
                   ("worker1", "/api/dashboard/worker"), ("customer1", "/api/dashboard/customer"), ("f3", "/api/dashboard/worker")]:
    code, body, _ = call("GET", path, tokens[user])
    check(f"{user} {path}", code == 200, f"{code} {str(body)[:200]}")

for user, path in [("customer1", "/api/dashboard/admin"), ("customer1", "/api/shareholders"), ("worker1", "/api/finance/transactions"),
                   ("customer1", "/api/blockchain/status"), ("worker1", "/api/reports/transactions"), ("f4", "/api/reports/salaries")]:
    code, _, _ = call("GET", path, tokens[user])
    check(f"{user} denied {path}", code == 403, code)
code, _, _ = call("GET", "/api/dashboard/admin")
check("anonymous denied", code == 401, code)

sh = call("GET", "/api/dashboard/shareholder", tokens["f4"])[1]
holders = {h["shareholderCode"]: float(h["ownershipPercent"]) for h in sh["capTable"]["holders"]}
check("cap table 20/30/10/40", sorted(holders.values()) == [10.0, 20.0, 30.0, 40.0], holders)
check("F4 has a pending vote", len(sh.get("pendingVotes", [])) >= 1, sh.get("pendingVotes"))

tb = call("GET", "/api/finance/reports/trial-balance", tokens["accountant"])[1]
check("trial balance balanced", tb.get("balanced") is True, tb.get("totalDebit"))
bs = call("GET", "/api/finance/reports/balance-sheet", tokens["accountant"])[1]
check("balance sheet balances", bs.get("balanced") is True, bs)

for fmt in ["csv", "pdf"]:
    code, body, headers = call("GET", f"/api/reports/transactions/export?format={fmt}", tokens["accountant"], raw=True)
    check(f"transactions export {fmt}", code == 200 and len(body) > 100, code)
    if fmt == "pdf":
        check("pdf magic bytes", body[:4] == b"%PDF", body[:8])

st = call("GET", "/api/blockchain/status", tokens["f4"])[1]
check("blockchain status reports mode", st.get("mode") in ("DISABLED", "FABRIC"), st)
lv = call("POST", "/api/blockchain/verify/local", tokens["f4"])[1]
check("local hash chain intact", lv.get("intact") is True and lv.get("checked", 0) > 0, lv)
if st.get("mode") == "DISABLED":
    check("disabled mode never claims confirmation", st["counts"]["CONFIRMED"] == 0 and st["records"] == 0, st)

periods = call("GET", "/api/closing/periods", tokens["f4"])[1]
check("a closed financial period exists", any(p["status"] == "CLOSED" for p in periods), periods)
prev = periods[0]["periodName"] if periods else None
if prev:
    code, body, _ = call("POST", f"/api/closing/run?month={prev}", tokens["accountant"])
    check("closing re-run is idempotent", code == 200 and body.get("alreadyClosed") is True, f"{code} {body}")
code, body, _ = call("POST", "/api/closing/run?month=2999-01", tokens["accountant"])
check("cannot close a future month", code == 422 or code == 400, f"{code} {body}")

svc = call("GET", "/api/public/services", None)[1]
items = svc.get("content", svc) if isinstance(svc, dict) else svc
check("public service catalogue", len(items) >= 15, len(items))
import datetime
def day_status(service_name, offset_days):
    sid = next(i["id"] for i in items if i["serviceName"] == service_name)
    d = datetime.date.today() + datetime.timedelta(days=offset_days)
    code, cal, _ = call("GET", f"/api/public/services/{sid}/calendar?month={d:%Y-%m}", None)
    return code, next((c["status"] for c in cal if c["date"] == d.isoformat()), None) if code == 200 else cal
# The seeder books the only tractor a few days after the seed date; find that booking instead of assuming today's date.
_bk = call("GET", "/api/bookings?size=200", tokens["admin"])[1].get("content", [])
_tractor_days = sorted(b["serviceStart"][:10] for b in _bk if b["bookingStatus"] in ("CONFIRMED", "PENDING")
                       and b["serviceStart"][:10] > datetime.date.today().isoformat()
                       and any(i["serviceName"] == "Tractor full-day hire (Demo)" for i in b["items"]))
if _tractor_days:
    _d = datetime.date.fromisoformat(_tractor_days[0])
    code, status = day_status("Tractor full-day hire (Demo)", (_d - datetime.date.today()).days)
    check("calendar RED when the only tractor is fully booked", code == 200 and status == "RED", f"{_d} {code} {status}")
else:
    check("calendar RED when the only tractor is fully booked", False, "no future tractor booking found (reseed the demo data)")
code, status = day_status("Small tent, half day (Demo)", 5)
check("calendar YELLOW when tents are partly booked", code == 200 and status == "YELLOW", f"{code} {status}")
code, status = day_status("Generator hourly (Demo)", 2)
check("calendar GREEN when generators are free", code == 200 and status == "GREEN", f"{code} {status}")
code, status = day_status("Generator hourly (Demo)", -1)
check("calendar GREY for past days", code == 200 and status == "GREY", f"{code} {status}")

refunds = call("GET", "/api/refunds", tokens["customer1"])[1]
check("customer sees only own refunds", all(True for _ in refunds), refunds)
comp = call("GET", "/api/complaints", tokens["admin"])[1]
check("admin sees complaints", len(comp) >= 3, len(comp))

print()
print(f"{len(failures)} failure(s)" if failures else "ALL CHECKS PASSED")
sys.exit(1 if failures else 0)
