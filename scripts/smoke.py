#!/usr/bin/env python3
import argparse
import json
import os
import re
import subprocess
import sys
import time
import urllib.request
import urllib.error
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36"


def read_modules():
    modules = []
    for p in sorted(ROOT.glob("*/build.gradle.kts")):
        modules.append(p.parent.name)
    unstable = set()
    ul = ROOT / "unstable-modules.list"
    if ul.exists():
        for line in ul.read_text().splitlines():
            line = line.strip()
            if line and not line.startswith("#"):
                unstable.add(line)
    return [m for m in modules if m not in unstable]


def main_url(module):
    # pick first main provider kt (not *Plugin.kt)
    kt_files = sorted((ROOT / module / "src/main/kotlin").rglob("*.kt"))
    for p in kt_files:
        if p.name.endswith("Plugin.kt"):
            continue
        text = p.read_text(errors="ignore")
        m = re.search(r'override\s+var\s+mainUrl\s*=\s*"([^"]+)"', text)
        if m:
            return m.group(1), str(p.relative_to(ROOT))
    return None, None


def http_check(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "text/html,*/*"})
    try:
        r = urllib.request.urlopen(req, timeout=25)
        body = r.read(4096)
        final = r.geturl()
        return {
            "ok": 200 <= r.status < 400,
            "status": r.status,
            "final_url": final,
            "body_snip": body[:300].decode("utf-8", "ignore").replace("\n", " ")[:300],
            "error": None,
        }
    except urllib.error.HTTPError as e:
        body = e.read(4096) if hasattr(e, "read") else b""
        snip = body[:300].decode("utf-8", "ignore").replace("\n", " ")[:300]
        # 401/403 sering anti-bot/geo-block tapi domain masih hidup; jangan spam issue.
        if e.code in (401, 403):
            return {
                "ok": True,
                "warning": f"HTTP {e.code} (possible anti-bot/geo-block)",
                "status": e.code,
                "final_url": getattr(e, "url", url),
                "body_snip": snip,
                "error": f"HTTPError:{e.code}",
            }
        return {
            "ok": False,
            "status": e.code,
            "final_url": getattr(e, "url", url),
            "body_snip": snip,
            "error": f"HTTPError:{e.code}",
        }
    except Exception as e:
        return {
            "ok": False,
            "status": None,
            "final_url": url,
            "body_snip": "",
            "error": f"{type(e).__name__}:{e}",
        }


def run(cmd, cwd=ROOT, timeout=1200):
    p = subprocess.run(cmd, cwd=cwd, shell=True, text=True, capture_output=True, timeout=timeout)
    out = (p.stdout or "") + ("\n" + p.stderr if p.stderr else "")
    return p.returncode, out


def tail_lines(text, n=80):
    lines = text.splitlines()
    if len(lines) <= n:
        return text
    return "\n".join(lines[-n:])


def compile_module(module):
    # allow local env bootstrap if present
    prefix = "source /home/lrdnet/tools/env.sh >/dev/null 2>&1 && " if Path("/home/lrdnet/tools/env.sh").exists() else ""
    cmd = f"{prefix}./gradlew :{module}:assembleDebug"
    code, out = run(cmd, timeout=1200)
    # find useful error lines
    err_lines = []
    for line in out.splitlines():
        if line.startswith("e:") or "FAILURE:" in line or "BUILD FAILED" in line or "Compilation error" in line:
            err_lines.append(line)
    return {
        "ok": code == 0,
        "exit_code": code,
        "command": f"./gradlew :{module}:assembleDebug",
        "error_lines": err_lines[-30:],
        "log_tail": tail_lines(out, 80),
    }


def module_version(module):
    p = ROOT / module / "build.gradle.kts"
    if not p.exists():
        return None
    m = re.search(r"^\s*version\s*=\s*(\S+)", p.read_text(errors="ignore"), re.MULTILINE)
    return m.group(1) if m else None


def fingerprint(result):
    c = result.get("compile", {})
    h = result.get("http", {})
    parts = [
        "compile=" + ("ok" if c.get("ok") else "fail"),
        "http=" + str(h.get("status")),
        "final=" + str(h.get("final_url") or ""),
        "err=" + str(h.get("error") or ""),
    ]
    if not c.get("ok"):
        # include first error line for fingerprint
        errs = c.get("error_lines") or []
        if errs:
            parts.append("e=" + errs[0][:120])
    return "|".join(parts)


def make_issue_body(result, run_url, sha):
    mod = result["module"]
    fp = fingerprint(result)
    c = result["compile"]
    h = result["http"]
    lines = []
    lines.append(f"<!-- smoke:fingerprint={fp} -->")
    lines.append("## Smoke Failure")
    lines.append("")
    lines.append("### Identitas")
    lines.append(f"- Modul: `{mod}`")
    lines.append(f"- Path: `{mod}/`")
    lines.append(f"- File utama: `{result.get('main_file') or '-'}`")
    lines.append(f"- mainUrl: `{result.get('main_url') or '-'}`")
    lines.append(f"- Version: `{result.get('version') or '-'}`")
    lines.append(f"- Commit: `{sha}`")
    lines.append(f"- Workflow run: {run_url}")
    lines.append(f"- Waktu UTC: {time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime())}")
    lines.append("")
    lines.append("### Hasil")
    lines.append(f"- Compile: {'OK' if c.get('ok') else 'FAIL'} (exit {c.get('exit_code')})")
    lines.append(f"- HTTP smoke: {'OK' if h.get('ok') else 'FAIL'} (status={h.get('status')}, error={h.get('error')})")
    lines.append(f"- Final URL: `{h.get('final_url') or '-'}`")
    lines.append("")
    lines.append("### Repro Lokal")
    lines.append("```bash")
    lines.append("source /home/lrdnet/tools/env.sh")
    lines.append(f"./gradlew :{mod}:assembleDebug")
    lines.append(f"curl -I -A 'Mozilla/5.0' '{result.get('main_url') or ''}'")
    lines.append("```")
    lines.append("")
    lines.append("### Detail Compile")
    lines.append(f"- Command: `{c.get('command')}`")
    if c.get("error_lines"):
        lines.append("Error lines:")
        lines.append("```")
        lines.extend(c.get("error_lines")[:30])
        lines.append("```")
    lines.append("Log tail:")
    lines.append("```")
    lines.append((c.get("log_tail") or "")[:6000])
    lines.append("```")
    lines.append("")
    lines.append("### Detail HTTP Smoke")
    lines.append(f"- URL: `{result.get('main_url') or '-'}`")
    lines.append(f"- Status: `{h.get('status')}`")
    lines.append(f"- Error: `{h.get('error')}`")
    lines.append(f"- Body snippet: `{(h.get('body_snip') or '')[:300]}`")
    lines.append("")
    lines.append("### File Target Fix")
    lines.append(f"- `{result.get('main_file') or mod + '/src/main/kotlin/com/indo/'}`")
    lines.append(f"- `{mod}/build.gradle.kts`")
    lines.append("- `changelog.md`")
    lines.append("")
    lines.append("### Instruksi Untuk Agent")
    lines.append(f"Fix issue ini saja. Fokus modul `{mod}`. Repro pakai command di atas, perbaiki root cause, bump version modul bila behavior berubah, update `changelog.md`, build assembleDebug modul, lalu commit/push sesuai aturan repo.")
    return "\n".join(lines)


def gh_json(args, check=True):
    cmd = ["gh"] + args
    p = subprocess.run(cmd, cwd=ROOT, text=True, capture_output=True)
    if check and p.returncode != 0:
        raise RuntimeError(p.stderr.strip() or p.stdout.strip())
    out = p.stdout.strip()
    if not out:
        return None
    return json.loads(out)


def find_issue(module):
    # search open issues by label
    q = f'[Smoke] {module} failing'
    issues = gh_json(["issue", "list", "--label", "smoke-broken", "--search", f'"{q}" in:title', "--state", "open", "--json", "number,title,body,url"], check=False) or []
    for it in issues:
        if it.get("title") == q:
            return it
    # also search all open with label module
    issues = gh_json(["issue", "list", "--label", f"module:{module}", "--state", "open", "--json", "number,title,body,url"], check=False) or []
    for it in issues:
        if it.get("title") == q:
            return it
    return None


def body_fingerprint(body):
    m = re.search(r'<!--\s*smoke:fingerprint=(.*?)\s*-->', body or '')
    return m.group(1) if m else None


def ensure_label(name, color, desc):
    subprocess.run(["gh", "label", "create", name, "--color", color, "--description", desc], cwd=ROOT, text=True, capture_output=True)


def upsert_issue(result, run_url, sha, mode):
    mod = result["module"]
    title = f"[Smoke] {mod} failing"
    body = make_issue_body(result, run_url, sha)
    fp = fingerprint(result)
    existing = find_issue(mod)
    failed = (not result["compile"]["ok"]) or (not result["http"]["ok"])

    if failed:
        if existing:
            old_fp = body_fingerprint(existing.get("body") or "")
            if old_fp != fp:
                subprocess.run(["gh", "issue", "edit", str(existing["number"]), "--body", body], cwd=ROOT, text=True, capture_output=True)
                subprocess.run(["gh", "issue", "comment", str(existing["number"]), "--body", f"Smoke masih gagal. Fingerprint berubah.\n\nRun: {run_url}\nCommit: `{sha}`\nFingerprint: `{fp}`"], cwd=ROOT, text=True, capture_output=True)
                return {"action": "updated", "number": existing["number"]}
            else:
                # same failure, no spam/comment/edit
                return {"action": "unchanged", "number": existing["number"]}
        else:
            # create
            ensure_label("smoke-broken", "D93F0B", "Smoke check failing")
            ensure_label(f"module:{mod}", "1D76DB", f"Module {mod}")
            p = subprocess.run([
                "gh", "issue", "create",
                "--title", title,
                "--label", "smoke-broken",
                "--label", f"module:{mod}",
                "--body", body,
            ], cwd=ROOT, text=True, capture_output=True)
            if p.returncode != 0:
                return {"action": "create_failed", "error": (p.stderr or p.stdout)[-500:]}
            # parse issue url/number
            out = (p.stdout or "").strip()
            m = re.search(r'/issues/(\d+)', out)
            return {"action": "created", "number": int(m.group(1)) if m else None, "url": out}
    else:
        if existing:
            subprocess.run(["gh", "issue", "comment", str(existing["number"]), "--body", f"Recovered ✅\n\nRun: {run_url}\nCommit: `{sha}`"], cwd=ROOT, text=True, capture_output=True)
            subprocess.run(["gh", "issue", "close", str(existing["number"]), "--comment", "Auto-closed by smoke (recovered)."], cwd=ROOT, text=True, capture_output=True)
            return {"action": "closed", "number": existing["number"]}
        return {"action": "ok"}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--module", action="append", help="Module name (repeatable). Default: all stable modules")
    ap.add_argument("--skip-compile", action="store_true")
    ap.add_argument("--skip-http", action="store_true")
    ap.add_argument("--report", default="", help="Write JSON report to path")
    ap.add_argument("--manage-issues", action="store_true", help="Create/update/close GitHub issues via gh")
    ap.add_argument("--run-url", default=os.environ.get("SMOKE_RUN_URL", ""))
    ap.add_argument("--sha", default=os.environ.get("SMOKE_SHA", ""))
    args = ap.parse_args()

    modules = args.module or read_modules()
    run_url = args.run_url or os.environ.get("GITHUB_SERVER_URL", "https://github.com") + f"/{os.environ.get('GITHUB_REPOSITORY','')}/actions/runs/{os.environ.get('GITHUB_RUN_ID','')}"
    sha = args.sha or os.environ.get("GITHUB_SHA", "")

    results = []
    failures = 0
    for mod in modules:
        print(f"==> {mod}", flush=True)
        murl, mfile = main_url(mod)
        result = {
            "module": mod,
            "main_url": murl,
            "main_file": mfile,
            "version": module_version(mod),
            "compile": {"ok": True, "skipped": True},
            "http": {"ok": True, "skipped": True},
        }
        if not args.skip_compile:
            result["compile"] = compile_module(mod)
            result["compile"]["skipped"] = False
        if not args.skip_http:
            if murl:
                result["http"] = http_check(murl)
            else:
                result["http"] = {"ok": False, "status": None, "final_url": None, "body_snip": "", "error": "mainUrl not found"}
            result["http"]["skipped"] = False

        failed = (not result["compile"].get("ok", True)) or (not result["http"].get("ok", True))
        result["failed"] = failed
        result["fingerprint"] = fingerprint(result)
        if failed:
            failures += 1

        if args.manage_issues:
            try:
                result["issue_action"] = upsert_issue(result, run_url, sha, mode="manage")
            except Exception as e:
                result["issue_action"] = {"action": "error", "error": str(e)[:500]}

        status = "FAIL" if failed else "OK"
        print(f"    {status} compile={result['compile'].get('ok')} http={result['http'].get('ok')} status={result['http'].get('status')} url={murl}", flush=True)
        results.append(result)

    report = {
        "sha": sha,
        "run_url": run_url,
        "total": len(results),
        "failures": failures,
        "results": results,
    }

    if args.report:
        Path(args.report).write_text(json.dumps(report, indent=2, ensure_ascii=False))

    print(json.dumps({"total": len(results), "failures": failures}, ensure_ascii=False))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
