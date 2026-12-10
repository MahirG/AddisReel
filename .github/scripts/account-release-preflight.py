"""Live preflight: never print passwords, provider tokens, keys or response bodies."""
import json
import os
import secrets
import sys
import urllib.request
import urllib.error
import time

ROOT = "https://addisreel-catalog.eddieaman475.workers.dev"
PROVIDER = "https://plouhhhdmxtpcacgvhhm.supabase.co"
UPDATES = "https://addisreel-updates.eddieaman475.workers.dev"

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None

opener = urllib.request.build_opener(NoRedirect())

def call(base, path, method="GET", body=None, headers=None):
    if base not in (ROOT, PROVIDER, UPDATES):
        raise RuntimeError("Unapproved service")
    req = urllib.request.Request(base + path, data=None if body is None else json.dumps(body).encode(), method=method,
        headers={"Accept":"application/json","Content-Type":"application/json",**(headers or {})})
    # Match the established release checks' explicit JSON negotiation.
    req.add_header("User-Agent", "AddisReel-Release-Preflight/1.1")
    # Only retry safe reads; never replay password or mutation POST requests.
    for attempt in range(3 if method == "GET" else 1):
        try:
            with opener.open(req, timeout=25) as res:
                raw = res.read(2_000_001)
                print("HTTP", res.status, path.split("?")[0], flush=True)
                return res.status, json.loads(raw) if raw else {}
        except urllib.error.HTTPError as e:
            print("HTTP", e.code, path.split("?")[0], flush=True)
            if method == "GET" and e.code in (429, 500, 502, 503, 504) and attempt < 2:
                time.sleep(2 ** attempt)
                continue
            return e.code, {}
        except (urllib.error.URLError, TimeoutError) as e:
            print("Transport failure", type(e).__name__, path.split("?")[0], flush=True)
            if method == "GET" and attempt < 2:
                time.sleep(2 ** attempt)
                continue
            raise RuntimeError("Service unavailable: " + path.split("?")[0]) from None
        except ValueError:
            raise RuntimeError("Invalid JSON: " + path.split("?")[0]) from None

def check(condition, label):
    if not condition:
        raise RuntimeError("FAIL " + label)
    print("PASS " + label, flush=True)

status, liveness = call(ROOT, "/health")
check(status == 200 and liveness.get("status") == "ok", "catalog worker liveness")
status, health = call(ROOT, "/health/ready")
print("Readiness state:", health.get("status","unavailable"), flush=True)
check(status == 200 and health.get("status") == "ok", "catalog readiness")
status, catalog = call(ROOT, "/v1/catalog")
check(status == 200 and isinstance(catalog.get("series"), list), "public catalog")
status, manifest = call(UPDATES, "/v1/latest")
check(status == 200 and isinstance(manifest.get("versionCode"),int) and 104 <= manifest["versionCode"] < int(os.environ.get("ADDISREEL_TARGET_VERSION_CODE","117")), "non-downgrade release readiness")
print("Current production version:", manifest.get("version"), flush=True)
status, config = call(ROOT, "/v1/viewer/supabase/config")
check(status == 200 and config.get("url") == PROVIDER and config.get("publishableKey","").startswith("sb_publishable_"), "pinned email provider")
for path in ("/v1/viewer/supabase/me","/v1/viewer/account","/v1/viewer/library"):
    status, _ = call(ROOT, path)
    check(status == 401, "anonymous private route rejected: " + path)
    status, _ = call(ROOT, path, headers={"Authorization":"Bearer ar1." + "0"*64})
    check(status == 401, "invalid session rejected: " + path)

email = os.environ.get("ADDISREEL_SMOKE_EMAIL","").strip()
password = os.environ.get("ADDISREEL_SMOKE_PASSWORD","")
if not email or not password:
    if "--require-account" in sys.argv:
        raise RuntimeError("Dedicated verified smoke viewer secrets are not configured")
    print("BLOCKED: positive sign-in and renewal test needs a dedicated verified smoke viewer.")
else:
    key = secrets.token_hex(32)
    app_auth = {"Authorization":"Bearer ar1."+key}
    provider_headers = {"apikey":config["publishableKey"]}
    access = None
    try:
        status, session = call(PROVIDER,"/auth/v1/token?grant_type=password","POST",{"email":email,"password":password},provider_headers)
        access, refresh = session.get("access_token"), session.get("refresh_token")
        check(status == 200 and bool(access) and bool(refresh), "password sign-in without OTP")
        def exchange(access_token):
            status, result = call(ROOT,"/v1/viewer/supabase/exchange","POST",{},{"Authorization":"Bearer "+access_token,"X-AddisReel-Session":key})
            check(status==200 and result.get("ok") and result.get("expiresIn",0)>0, "app session exchange")
            status, result = call(ROOT,"/v1/viewer/supabase/me",headers=app_auth)
            check(status==200 and result.get("authenticated") is True,"verified viewer session")
            status, _ = call(ROOT,"/v1/viewer/library",headers=app_auth)
            check(status==200,"private library")
        exchange(access)
        status, session = call(PROVIDER,"/auth/v1/token?grant_type=refresh_token","POST",{"refresh_token":refresh},provider_headers)
        access = session.get("access_token")
        check(status==200 and bool(access) and bool(session.get("refresh_token")),"silent provider renewal")
        exchange(access)
    finally:
        call(ROOT,"/v1/viewer/logout","POST",headers=app_auth)
        if access:
            call(PROVIDER,"/auth/v1/logout?scope=local","POST",headers={**provider_headers,"Authorization":"Bearer "+access})
    status, _ = call(ROOT,"/v1/viewer/account",headers=app_auth)
    check(status==401,"app session revoked after sign-out")

if "--require-social" in sys.argv:
    import re
    checked = False
    for story in catalog["series"][:10]:
        sid = story.get("id","")
        if not re.fullmatch(r"[a-z0-9][a-z0-9-]{0,63}",sid):
            continue
        status, episodes = call(ROOT, f"/v1/series/{sid}/episodes")
        if status != 200:
            continue
        numbers = [item.get("number") for item in episodes.get("episodes", []) if isinstance(item, dict)]
        for number in numbers[:5]:
            if not isinstance(number,int) or not 1<=number<=999999:
                continue
            path = f"/v1/social/{sid}/{number}"
            status, _ = call(ROOT,path)
            if status!=200:
                continue
            # Invalid mutation body cannot create a like even on old backend.
            status, _ = call(ROOT,path+"/like","PUT",{},{"Authorization":"Bearer "+secrets.token_hex(32)})
            check(status==401,"guest social write denied by live backend")
            checked = True
            break
        if checked: break
    check(checked,"public episode available for social authorization probe")
