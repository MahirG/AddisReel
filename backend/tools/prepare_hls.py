#!/usr/bin/env python3
"""Prepare a licensed MP4 as adaptive HLS for AddisReel Studio upload.

Usage: python3 backend/tools/prepare_hls.py input.mp4 output-directory
Requires ffmpeg and ffprobe installed. This is an offline processing tool,
NOT an automatic Cloudflare background transcoding service.
"""
import json
import math
import pathlib
import shutil
import subprocess
import sys

def run(args):
    subprocess.run(args, check=True)

def display_dimensions(stream):
    width, height = int(stream.get("width", 0)), int(stream.get("height", 0))
    if min(width, height) < 2:
        raise SystemExit("Invalid video dimensions")
    rotation = stream.get("tags", {}).get("rotate", 0)
    for side in stream.get("side_data_list", []):
        if "rotation" in side:
            rotation = side["rotation"]
            break
    try:
        angle = float(rotation)
        if math.isfinite(angle) and abs(round(angle)) % 180 == 90:
            width, height = height, width
    except (TypeError, ValueError):
        pass
    return width, height

def rendition_dimensions(width, height, short_edge):
    # Explicit even dimensions for H.264, keeping the original orientation.
    even = lambda value: max(2, 2 * round(value / 2))
    if width <= height:
        return short_edge, even(height * short_edge / width)
    return even(width * short_edge / height), short_edge

def main():
    if len(sys.argv) != 3:
        raise SystemExit("Usage: prepare_hls.py INPUT.mp4 OUTPUT_DIRECTORY")
    source = pathlib.Path(sys.argv[1]).resolve()
    output = pathlib.Path(sys.argv[2]).resolve()
    if not source.is_file():
        raise SystemExit("Input must be an existing video file")
    if output.exists() and any(output.iterdir()):
        raise SystemExit("Output directory must be empty (avoid stale segments)")
    for tool in ("ffmpeg", "ffprobe"):
        if not shutil.which(tool):
            raise SystemExit(f"{tool} is required")
    info = json.loads(subprocess.check_output([
        "ffprobe", "-v", "error", "-protocol_whitelist", "file,pipe", "-show_streams", "-of", "json", str(source)
    ]))
    videos = [s for s in info.get("streams", []) if s.get("codec_type") == "video"
              and not s.get("disposition", {}).get("attached_pic", 0)]
    if not videos:
        raise SystemExit("Input has no playable video stream")
    has_audio = any(s.get("codec_type") == "audio" for s in info.get("streams", []))
    output.mkdir(parents=True, exist_ok=True)
    # Two renditions share the same source but have independent HLS playlists.
    # Use scaled-down variants only; never upscale low-resolution sources.
    video_stream = videos[0]
    width, height = display_dimensions(video_stream)
    # For portrait shorts, target the short edge to preserve portrait framing.
    short_edge = min(width, height)
    targets = [x for x in (240, 360, 480, 720, 1080) if short_edge >= x]
    rates = {240: (180, 250, 48), 360: (350, 450, 64), 480: (650, 850, 80), 720: (1250, 1600, 96), 1080: (2400, 3200, 128)}
    if not targets:
        targets = [short_edge // 2 * 2]
    variants = []
    for target in targets:
        label = f"v{target}"
        folder = output / label
        folder.mkdir(exist_ok=True)
        args = ["ffmpeg", "-hide_banner", "-nostdin", "-xerror", "-y", "-protocol_whitelist", "file,pipe", "-i", str(source),
                "-map", "0:V:0"]
        if has_audio:
            args += ["-map", "0:a:0"]
        rate, peak, audio = rates.get(target, rates[240])
        out_width, out_height = rendition_dimensions(width, height, target)
        args += ["-vf", f"scale={out_width}:{out_height}",
                 "-c:v", "libx264", "-preset", "veryfast", "-crf", "23",
                 "-maxrate", f"{peak}k", "-bufsize", f"{peak*2}k",
                 "-r", "24", "-force_key_frames", "expr:gte(t,n_forced*2)",
                 "-pix_fmt", "yuv420p", "-g", "48", "-keyint_min", "48",
                 "-sc_threshold", "0"]
        if has_audio:
            args += ["-c:a", "aac", "-b:a", f"{audio}k"]
        args += ["-f", "hls", "-hls_time", "2", "-hls_playlist_type", "vod", "-hls_flags", "independent_segments",
                 "-hls_segment_filename", str(folder / "segment_%05d.ts"),
                 str(folder / "index.m3u8")]
        run(args)
        playlist = folder / "index.m3u8"
        if "#EXT-X-ENDLIST" not in playlist.read_text(encoding="utf-8") or not list(folder.glob("*.ts")):
            raise RuntimeError("Incomplete VOD rendition: " + label)
        # Decode each completed variant before advertising it to viewers.
        run(["ffmpeg", "-v", "error", "-xerror", "-nostdin", "-protocol_whitelist",
             "file,pipe,crypto", "-i", str(playlist), "-f", "null", "-"])
        variants.append((label, out_width, out_height, peak, audio if has_audio else 0))
    lines = ["#EXTM3U", "#EXT-X-VERSION:3", "#EXT-X-INDEPENDENT-SEGMENTS"]
    for label, out_width, out_height, peak, audio in variants:
        # Conservative advertised bandwidth; clients adapt from actual throughput.
        bandwidth = int((peak+audio)*1000*1.15)
        lines += [f"#EXT-X-STREAM-INF:BANDWIDTH={bandwidth},RESOLUTION={out_width}x{out_height},FRAME-RATE=24.000", f"{label}/index.m3u8"]
    (output / "master.m3u8").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"Prepared {len(variants)} HLS rendition(s) in {output}")
    print("Upload the entire output folder to the episode's HLS directory in Studio.")

if __name__ == "__main__":
    main()
