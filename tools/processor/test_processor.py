"""HyperEncode regression checks; no network or FFmpeg required."""
import json
import unittest
from unittest.mock import patch, Mock
import addisreel_processor as p

class EncoderTests(unittest.TestCase):
    def test_duration_fallback(self):
        self.assertEqual(p.valid_duration("N/A", "nan", "-1", "12.5"), 12.5)
        self.assertEqual(p.valid_duration(None, "inf", 0), 0)

    def test_rotated_phone_footage(self):
        self.assertEqual(p.display_dimensions({"width":1920,"height":1080,
            "side_data_list":[{"rotation":-90}]}), (1080,1920))
        self.assertEqual(p.display_dimensions({"width":1920,"height":1080}), (1920,1080))

    @patch.object(p.subprocess, "run")
    def test_probe_ignores_cover_art(self, run):
        run.return_value.stdout=json.dumps({"format":{"duration":"20"},"streams":[
            {"codec_type":"video","disposition":{"attached_pic":1},"width":600,"height":600},
            {"codec_type":"video","codec_name":"h264","width":720,"height":1280,"duration":"N/A","pix_fmt":"yuv420p"},
            {"codec_type":"audio"}]})
        result=p.probe("sample.mp4")
        self.assertEqual((result["width"],result["height"],result["duration"]),(720,1280,20))
        self.assertTrue(result["has_audio"])

    @patch.object(p, "process")
    @patch.object(p, "api")
    @patch.object(p.shutil, "which", return_value="ffmpeg")
    @patch.object(p, "TOKEN", "x"*40)
    @patch("sys.argv", ["processor","--once"])
    def test_once_processes_exactly_one_job(self, which, api, process):
        api.return_value={"job":{"seriesId":"demo","episodeNumber":1}}
        p.main()
        process.assert_called_once()
        api.assert_called_once()

if __name__ == "__main__":
    unittest.main()
