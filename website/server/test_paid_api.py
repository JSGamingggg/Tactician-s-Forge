#!/usr/bin/env python3
"""End-to-end test for server/paid_api.py — no Stripe, no real keys.

Writes a temp keys file (hashes of two known test keys, one with a
2-request quota, plus one revoked key) and a temp data dir, starts the
real backend against them, then checks:

  1. status: configured:true with the keys file present.
  2. missing key -> 401 missing_key; wrong key -> 401 invalid_key;
     revoked key -> 401 invalid_key.
  3. good key (X-API-Key and Bearer) -> 200, the data file's exact
     bytes, plan/quota headers, and the raw key never in the response.
  4. quota: the 2-request key answers 429 quota_exceeded on request 3.
  5. unknown path -> 404 not_found; POST -> 405.
  6. not configured: a second instance with no keys file answers
     status configured:false and 503 not_configured on keyed routes.
  7. issue_api_key.py round-trip: issue -> the printed key works;
     revoke -> it stops working; list never prints a full key.

Run:  python3 server/test_paid_api.py
Exit 0 = all checks passed.
"""
import hashlib
import json
import os
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
PORT = 12779
PORT2 = 12780
BASE = "http://127.0.0.1:%d" % PORT
BASE2 = "http://127.0.0.1:%d" % PORT2

KEY_OK = "tfk_test_ok_00000000000000000000000000000000"
KEY_QUOTA = "tfk_test_quota_000000000000000000000000000"
KEY_REVOKED = "tfk_test_revoked_0000000000000000000000000"

failures = []


def check(name, cond, detail=""):
    print("%s %s%s" % ("PASS" if cond else "FAIL", name,
                         (" — " + detail) if (detail and not cond) else ""))
    if not cond:
        failures.append(name)


def req(base, path, key=None, bearer=False, method="GET"):
    r = urllib.request.Request(base + path, method=method)
    if key:
        if bearer:
            r.add_header("Authorization", "Bearer " + key)
        else:
            r.add_header("X-API-Key", key)
    try:
        with urllib.request.urlopen(r, timeout=5) as resp:
            return resp.status, dict(resp.headers), resp.read()
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read()


def wait_up(base):
    for _ in range(50):
        try:
            status, _, _ = req(base, "/api/v1/status")
            if status == 200:
                return True
        except Exception:
            pass
        time.sleep(0.1)
    return False


def sha(k):
    return hashlib.sha256(k.encode()).hexdigest()


def main():
    tmp = tempfile.mkdtemp(prefix="tft-paid-api-test-")
    data_dir = os.path.join(tmp, "data")
    os.makedirs(data_dir)
    comps = {"set": 19, "live": [{"id": "test-comp"}], "pbe": []}
    with open(os.path.join(data_dir, "set19_comps.json"), "w") as fh:
        json.dump(comps, fh)
    with open(os.path.join(data_dir, "catalog_version.json"), "w") as fh:
        json.dump({"version": 1}, fh)
    keys_file = os.path.join(tmp, "keys.json")
    with open(keys_file, "w") as fh:
        json.dump({"keys": [
            {"id": "key_ok", "sha256": sha(KEY_OK), "plan": "standard",
             "monthlyQuota": 10000, "revoked": False},
            {"id": "key_quota", "sha256": sha(KEY_QUOTA), "plan": "mini",
             "monthlyQuota": 2, "revoked": False},
            {"id": "key_revoked", "sha256": sha(KEY_REVOKED),
             "plan": "standard", "monthlyQuota": 10000, "revoked": True},
        ]}, fh)
    state_file = os.path.join(tmp, "state.json")

    env = dict(os.environ, PAID_API_KEYS_FILE=keys_file,
               PAID_API_DATA_DIR=data_dir, PAID_API_STATE_FILE=state_file,
               PAID_API_HOST="127.0.0.1", PAID_API_PORT=str(PORT))
    proc = subprocess.Popen(
        [sys.executable, os.path.join(HERE, "paid_api.py")], env=env,
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    env2 = dict(os.environ, PAID_API_KEYS_FILE="",
                PAID_API_DATA_DIR=data_dir,
                PAID_API_STATE_FILE=os.path.join(tmp, "state2.json"),
                PAID_API_HOST="127.0.0.1", PAID_API_PORT=str(PORT2))
    proc2 = subprocess.Popen(
        [sys.executable, os.path.join(HERE, "paid_api.py")], env=env2,
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    try:
        check("server starts", wait_up(BASE) and wait_up(BASE2))

        status, _, body = req(BASE, "/api/v1/status")
        check("status configured", status == 200
              and json.loads(body)["configured"] is True)
        status, _, body = req(BASE2, "/api/v1/status")
        check("status not configured", status == 200
              and json.loads(body)["configured"] is False)
        status, _, body = req(BASE2, "/api/v1/comps", key=KEY_OK)
        check("not configured -> 503", status == 503
              and json.loads(body)["error"] == "not_configured")

        status, _, body = req(BASE, "/api/v1/comps")
        check("missing key -> 401", status == 401
              and json.loads(body)["error"] == "missing_key")
        status, _, body = req(BASE, "/api/v1/comps", key="tfk_wrong")
        check("wrong key -> 401", status == 401
              and json.loads(body)["error"] == "invalid_key")
        status, _, body = req(BASE, "/api/v1/comps", key=KEY_REVOKED)
        check("revoked key -> 401", status == 401
              and json.loads(body)["error"] == "invalid_key")

        status, headers, body = req(BASE, "/api/v1/comps", key=KEY_OK)
        check("good key -> 200 + exact data", status == 200
              and json.loads(body) == comps)
        check("plan/quota headers", headers.get("X-API-Plan") == "standard"
              and headers.get("X-Quota-Limit") == "10000"
              and int(headers.get("X-Quota-Used", "0")) >= 1)
        check("key never echoed", KEY_OK.encode() not in body)
        status, _, body = req(BASE, "/api/v1/version", key=KEY_OK,
                              bearer=True)
        check("bearer auth works", status == 200
              and json.loads(body) == {"version": 1})

        for i in range(2):
            status, _, _ = req(BASE, "/api/v1/comps", key=KEY_QUOTA)
            check("quota request %d ok" % (i + 1), status == 200)
        status, _, body = req(BASE, "/api/v1/comps", key=KEY_QUOTA)
        err = json.loads(body)
        check("quota exceeded -> 429", status == 429
              and err["error"] == "quota_exceeded"
              and err["quota"] == 2 and err["used"] == 2)

        status, _, body = req(BASE, "/api/v1/nope", key=KEY_OK)
        check("unknown path -> 404", status == 404
              and json.loads(body)["error"] == "not_found")
        status, _, body = req(BASE, "/api/v1/comps", key=KEY_OK,
                              method="POST")
        check("POST -> 405", status == 405)

        # issue_api_key.py round-trip against the live keys file.
        out = subprocess.run(
            [sys.executable, os.path.join(HERE, "issue_api_key.py"),
             "--keys-file", keys_file, "issue", "--plan", "test",
             "--quota", "5", "--ref", "pi_test"],
            capture_output=True, text=True)
        new_key = ""
        for line in out.stdout.splitlines():
            line = line.strip()
            if line.startswith("tfk_"):
                new_key = line
        check("issue prints a key once", out.returncode == 0
              and len(new_key) > 20)
        status, _, _ = req(BASE, "/api/v1/comps", key=new_key)
        check("issued key works without restart", status == 200)
        out = subprocess.run(
            [sys.executable, os.path.join(HERE, "issue_api_key.py"),
             "--keys-file", keys_file, "list"],
            capture_output=True, text=True)
        check("list shows ids, never keys",
              "key_ok" in out.stdout and new_key not in out.stdout
              and KEY_OK not in out.stdout)
        with open(keys_file) as fh:
            stored = fh.read()
        check("only the hash is stored", new_key not in stored
              and sha(new_key) in stored)
        kid = [e["id"] for e in json.loads(stored)["keys"]
               if e.get("plan") == "test"][0]
        out = subprocess.run(
            [sys.executable, os.path.join(HERE, "issue_api_key.py"),
             "--keys-file", keys_file, "revoke", "--id", kid],
            capture_output=True, text=True)
        status, _, _ = req(BASE, "/api/v1/comps", key=new_key)
        check("revoked key stops working", out.returncode == 0
              and status == 401)
    finally:
        proc.terminate()
        proc2.terminate()
        try:
            out, _ = proc.communicate(timeout=5)
            if failures:
                print("--- server log ---\n" + out)
        except Exception:
            proc.kill()

    print()
    if failures:
        print("FAILED (%d): %s" % (len(failures), ", ".join(failures)))
        return 1
    print("paid API checks OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
