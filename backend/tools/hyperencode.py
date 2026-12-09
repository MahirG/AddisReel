#!/usr/bin/env python3
"""HyperEncode local agent. Runs on a trusted PC, not inside Cloudflare."""
import argparse
import logging
from logging.handlers import RotatingFileHandler
import os
from pathlib import Path
import random
import shutil
import sys
import time
from urllib.parse import urlsplit
import processor_runner as runner

LOG = logging.getLogger("hyperencode")

def run_cycle(call, process, report):
    # Do not retry ambiguous claims: a lost HTTP response may have claimed a job.
    job = call("/v1/processor/claim", method="POST").get("job")
    if not job:
        return False
    LOG.info("Claimed job %s", job["id"])
    try:
        process(job)
    except Exception as exc:
        LOG.error("Conversion failed (%s); original retained", type(exc).__name__)
        try:
            report(job["id"], "failed", 0, "Local encoder failed: " + type(exc).__name__)
        except Exception as status_error:
            LOG.error("Could not report failure (%s); review stalled job before retry", type(status_error).__name__)
    else:
        LOG.info("Verified HLS uploaded for job %s", job["id"])
    return True

def serve(call, process, report, idle=12, max_backoff=120, sleep=time.sleep, jitter=random.uniform):
    delay = idle
    while True:
        try:
            worked = run_cycle(call, process, report)
        except Exception as exc:
            LOG.warning("Queue unavailable (%s); reconnecting", type(exc).__name__)
            sleep(delay + jitter(0, min(3, delay / 4)))
            delay = min(max_backoff, delay * 2)
            continue
        delay = idle
        if not worked:
            sleep(idle + jitter(0, 2))

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--idle", type=int, default=12)
    parser.add_argument("--once", action="store_true")
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--log-dir", type=Path, default=Path.home()/".addisreel"/"hyperencode"/"logs")
    args=parser.parse_args()
    args.log_dir.mkdir(parents=True, exist_ok=True)
    fmt=logging.Formatter("%(asctime)s %(levelname)s %(message)s")
    handler=RotatingFileHandler(args.log_dir/"encoder.log",maxBytes=2*1024*1024,backupCount=3,encoding="utf-8")
    handler.setFormatter(fmt)
    logging.basicConfig(level=logging.INFO,handlers=[handler,logging.StreamHandler()])
    if not 10 <= args.idle <= 120:
        parser.error("--idle must be between 10 and 120 seconds")
    if not all(shutil.which(x) for x in ("ffmpeg","ffprobe")):
        parser.error("Install FFmpeg and FFprobe on PATH")
    url=urlsplit(runner.API)
    if url.scheme!="https" or url.hostname!="addisreel-catalog.eddieaman475.workers.dev" or url.username or url.password or url.path or url.query or url.fragment or url.port not in (None,443):
        parser.error("Unexpected catalog URL; refusing to transmit processor credentials")
    if len(runner.TOKEN)<32:
        parser.error("Processor token must be configured securely")
    if args.check:
        LOG.info("Local encoder prerequisites are present; network authentication not tested")
        return
    try:
        if args.once:
            run_cycle(runner.call,runner.process,runner.report)
        else:
            LOG.info("HyperEncode ready; checking durable queue every %s seconds when idle",args.idle)
            serve(runner.call,runner.process,runner.report,idle=args.idle)
    except KeyboardInterrupt:
        LOG.info("Encoder stopped by operator; inspect any interrupted job before retrying")

if __name__=="__main__":
    main()
