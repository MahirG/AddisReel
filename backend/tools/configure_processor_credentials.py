#!/usr/bin/env python3
"""Configure the same high-entropy processor credential in GitHub and Cloudflare.
Run on a trusted computer with authenticated gh and a narrowly scoped
CLOUDFLARE_API_TOKEN in the environment. Never print or commit the credential.
"""
import json
import os
import secrets
import subprocess
import urllib.request
import urllib.error
import sys

REPO="MahirG/AddisReel"
ACCOUNT="8cd3c74c816b359895b11913b51da3e4"
WORKER="addisreel-catalog"
API=f"https://api.cloudflare.com/client/v4/accounts/{ACCOUNT}/workers/scripts/{WORKER}"

def cf_request(path,method="GET",body=None):
    api_token=os.environ.get("CLOUDFLARE_API_TOKEN")
    if not api_token:
        raise RuntimeError("Set a Cloudflare Workers Scripts Edit API token in the environment first.")
    headers={"Authorization":"Bearer "+api_token,"Accept":"application/json"}
    if body is not None:
        headers["Content-Type"]="application/json"
    req=urllib.request.Request(API+path,headers=headers,method=method,
        data=None if body is None else json.dumps(body).encode())
    try:
        with urllib.request.urlopen(req,timeout=30) as response:
            result=json.load(response)
    except urllib.error.HTTPError as exc:
        raise RuntimeError(f"Cloudflare request failed (HTTP {exc.code}). No token was printed.") from None
    if not result.get("success"):
        raise RuntimeError("Cloudflare rejected the operation.")
    return result.get("result")

def main():
    subprocess.run(["gh","auth","status"],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    settings=cf_request("/settings")
    if any(b.get("name")=="PROCESSOR_TOKEN" for b in settings.get("bindings",[])):
        raise RuntimeError("A processor binding already exists. Refusing silent credential rotation.")
    if "--apply" not in sys.argv:
        print("Preflight passed. Run with --apply to configure both services.")
        return
    token=secrets.token_urlsafe(48)
    # GitHub reads the secret from stdin; it never appears in command arguments.
    subprocess.run(["gh","secret","set","ADDISREEL_PROCESSOR_TOKEN","--repo",REPO],
        input=token.encode(),check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    cf_request("/secrets","PUT",{"name":"PROCESSOR_TOKEN","text":token,"type":"secret_text"})
    check=cf_request("/settings")
    if not any(b.get("name")=="PROCESSOR_TOKEN" and b.get("type")=="secret_text" for b in check.get("bindings",[])):
        raise RuntimeError("Cloudflare binding not confirmed; inspect the dashboard.")
    print("Both processor secret stores configured. Run the processor verification workflow next.")

if __name__=="__main__":
    try:
        main()
    except (RuntimeError,OSError,subprocess.CalledProcessError) as error:
        print("Setup stopped:",str(error),file=sys.stderr)
        sys.exit(1)
