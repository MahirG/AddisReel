#!/usr/bin/env python3
"""Offline conversion smoke: synthetic content only, no credentials or live uploads."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

HERE=Path(__file__).resolve().parent
def run(*args):
    return subprocess.run(args,check=True,stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=120)
class ConversionSmoke(unittest.TestCase):
    def test_common_containers(self):
        with tempfile.TemporaryDirectory(prefix="addisreel-format-test-") as folder:
            root=Path(folder)
            mp4=root/"fixture.mp4"
            run("ffmpeg","-hide_banner","-loglevel","error","-y","-f","lavfi","-i","testsrc2=size=240x426:rate=24","-f","lavfi","-i","sine=frequency=440:sample_rate=44100","-t","2","-c:v","libx264","-pix_fmt","yuv420p","-c:a","aac","-shortest",str(mp4))
            for suffix in ("mp4","mov","mkv","avi","webm"):
                with self.subTest(container=suffix):
                    source=mp4 if suffix=="mp4" else root/("fixture."+suffix)
                    if suffix in ("mov","mkv"):
                        run("ffmpeg","-hide_banner","-loglevel","error","-y","-i",str(mp4),"-c","copy",str(source))
                    elif suffix=="avi":
                        run("ffmpeg","-hide_banner","-loglevel","error","-y","-i",str(mp4),"-c:v","mpeg4","-c:a","mp3",str(source))
                    elif suffix=="webm":
                        run("ffmpeg","-hide_banner","-loglevel","error","-y","-i",str(mp4),"-c:v","libvpx-vp9","-c:a","libopus",str(source))
                    private=root/(suffix+".bin")
                    private.write_bytes(source.read_bytes())
                    output=root/(suffix+"-hls")
                    run(sys.executable,str(HERE/"prepare_hls.py"),str(private),str(output))
                    master=output/"master.m3u8"
                    self.assertTrue(master.is_file())
                    probe=run("ffprobe","-v","error","-show_streams","-of","json",str(master))
                    streams=json.loads(probe.stdout)["streams"]
                    video=next(s for s in streams if s["codec_type"]=="video")
                    audio=next(s for s in streams if s["codec_type"]=="audio")
                    self.assertEqual(video["codec_name"],"h264")
                    self.assertEqual(audio["codec_name"],"aac")
                    self.assertEqual(video["width"],240)
                    self.assertEqual(video["height"],426)
                    self.assertTrue(list(output.rglob("*.ts")))
    def test_native_1080p_portrait_ladder(self):
        with tempfile.TemporaryDirectory(prefix="addisreel-hyperstream-") as folder:
            root=Path(folder)
            source=root/"portrait.mp4"
            run("ffmpeg","-hide_banner","-loglevel","error","-y","-f","lavfi","-i","color=c=blue:size=1080x1920:rate=24","-t","0.5","-c:v","libx264","-threads","2","-pix_fmt","yuv420p",str(source))
            output=root/"hls"
            run(sys.executable,str(HERE/"prepare_hls.py"),str(source),str(output))
            master=(output/"master.m3u8").read_text()
            self.assertIn("RESOLUTION=1080x1920",master)
            self.assertIn("RESOLUTION=240x426",master)
            self.assertEqual(master.count("#EXT-X-STREAM-INF:"),5)
            for target in (240,360,480,720,1080):
                playlist=output/("v"+str(target))/"index.m3u8"
                self.assertIn("#EXT-X-ENDLIST",playlist.read_text())
                self.assertTrue(list(playlist.parent.glob("*.ts")))
            probe=json.loads(run("ffprobe","-v","error","-show_streams","-of","json",str(output/"v1080"/"index.m3u8")).stdout)
            video=next(s for s in probe["streams"] if s["codec_type"]=="video")
            self.assertEqual((video["width"],video["height"]),(1080,1920))
    def test_invalid_source_fails(self):
        with tempfile.TemporaryDirectory() as folder:
            source=Path(folder)/"invalid.bin";source.write_bytes(b"not a video")
            result=subprocess.run([sys.executable,str(HERE/"prepare_hls.py"),str(source),str(Path(folder)/"out")],capture_output=True,timeout=30)
            self.assertNotEqual(result.returncode,0)
            self.assertFalse((Path(folder)/"out"/"master.m3u8").exists())
if __name__=="__main__":
    unittest.main()
