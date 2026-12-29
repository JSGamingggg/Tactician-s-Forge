#!/usr/bin/env python3
"""Issue, list and revoke Tactician's Forge paid API keys.

Keys are issued BY HAND after a Stripe payment (see
server/MONETISATION.md): the buyer pays on Stripe, quotes their
payment reference on the Discord, and Jordon runs this tool. The full
key is printed ONCE — only its SHA-256 hash is stored, so a lost key
cannot be recovered, only revoked and re-issued.

No personal data is stored: an entry is {id, sha256, plan,
monthlyQuota, created, revoked, ref} where `ref` is Jordon's own note
(e.g. the Stripe payment reference) — never a name or email address.

Usage:
  python3 issue_api_key.py --keys-file /root/tft-paid-api-keys.json \
      issue --plan standard --quota 10000 --ref pi_3abc...
  python3 issue_api_key.py --keys-file /root/tft-paid-api-keys.json list
  python3 issue_api_key.py --keys-file /root/tft-paid-api-keys.json \
      revoke --id key_1a2b3c4d

The keys file can also come from the PAID_API_KEYS_FILE env var.
monthlyQuota 0 = unlimited.
"""

import argparse
import hashlib
import json
import os
import secrets
import sys
import uuid
from datetime import datetime, timezone


def load(path):
    if os.path.isfile(path):
        with open(path, encoding="utf-8") as fh:
            data = json.load(fh)
        if isinstance(data, dict) and isinstance(data.get("keys"), list):
            return data
    return {"keys": []}


def save(path, data):
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as fh:
        json.dump(data, fh, indent=2)
    os.replace(tmp, path)


def main(argv):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--keys-file",
                    default=os.environ.get("PAID_API_KEYS_FILE", ""),
                    help="keys JSON file (or set PAID_API_KEYS_FILE)")
    sub = ap.add_subparsers(dest="cmd", required=True)
    p_issue = sub.add_parser("issue", help="issue a new key (printed once)")
    p_issue.add_argument("--plan", default="standard")
    p_issue.add_argument("--quota", type=int, default=10000,
                         help="monthly request allowance (0 = unlimited)")
    p_issue.add_argument("--ref", default="",
                         help="own note, e.g. the Stripe payment reference")
    sub.add_parser("list", help="list issued keys (ids only, never keys)")
    p_revoke = sub.add_parser("revoke", help="revoke a key by id")
    p_revoke.add_argument("--id", required=True)
    args = ap.parse_args(argv)

    if not args.keys_file:
        print("error: --keys-file or PAID_API_KEYS_FILE is required",
              file=sys.stderr)
        return 2
    data = load(args.keys_file)

    if args.cmd == "issue":
        key = "tfk_" + secrets.token_hex(24)
        entry = {
            "id": "key_" + uuid.uuid4().hex[:8],
            "sha256": hashlib.sha256(key.encode("utf-8")).hexdigest(),
            "plan": args.plan,
            "monthlyQuota": args.quota,
            "created": datetime.now(timezone.utc).strftime(
                "%Y-%m-%dT%H:%M:%SZ"),
            "revoked": False,
            "ref": args.ref,
        }
        data["keys"].append(entry)
        save(args.keys_file, data)
        print("Key issued — show it to the buyer ONCE, it is not stored:")
        print()
        print("  " + key)
        print()
        print("id=%s plan=%s monthlyQuota=%s"
              % (entry["id"], entry["plan"],
                 entry["monthlyQuota"] or "unlimited"))
        return 0

    if args.cmd == "list":
        if not data["keys"]:
            print("(no keys issued)")
            return 0
        for e in data["keys"]:
            print("%s  plan=%-10s quota=%-8s created=%s  %s" % (
                e.get("id"), e.get("plan"),
                e.get("monthlyQuota") or "unlimited",
                e.get("created"), "REVOKED" if e.get("revoked") else ""))
        return 0

    if args.cmd == "revoke":
        for e in data["keys"]:
            if e.get("id") == args.id:
                e["revoked"] = True
                save(args.keys_file, data)
                print("revoked %s" % args.id)
                return 0
        print("error: no key with id %s" % args.id, file=sys.stderr)
        return 1

    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
