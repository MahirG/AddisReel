import unittest
from unittest.mock import Mock
import hyperencode as agent

class HyperEncodeTests(unittest.TestCase):
    def test_idle_does_not_process(self):
        call=Mock(return_value={"job":None})
        process=Mock()
        report=Mock()
        self.assertFalse(agent.run_cycle(call,process,report))
        call.assert_called_once_with("/v1/processor/claim",method="POST")
        process.assert_not_called()
        report.assert_not_called()

    def test_claimed_job_uses_existing_verified_pipeline(self):
        job={"id":"test"}
        process=Mock()
        report=Mock()
        self.assertTrue(agent.run_cycle(Mock(return_value={"job":job}),process,report))
        process.assert_called_once_with(job)
        report.assert_not_called()

    def test_failure_report_preserves_original_and_does_not_requeue(self):
        job={"id":"test"}
        call=Mock(return_value={"job":job})
        report=Mock()
        self.assertTrue(agent.run_cycle(call,Mock(side_effect=RuntimeError("secret")),report))
        report.assert_called_once_with("test","failed",0,"Local encoder failed: RuntimeError")
        self.assertEqual(call.call_count,1)

    def test_network_backoff_resets_after_success(self):
        call=Mock(side_effect=[OSError(),OSError(),{"job":None},KeyboardInterrupt()])
        sleep=Mock()
        with self.assertRaises(KeyboardInterrupt):
            agent.serve(call,Mock(),Mock(),idle=12,sleep=sleep,jitter=lambda *_:0)
        self.assertEqual([x.args[0] for x in sleep.call_args_list],[12,24,12])

    def test_busy_queue_drains_without_idle_delay(self):
        call=Mock(side_effect=[{"job":{"id":"a"}},{"job":{"id":"b"}},KeyboardInterrupt()])
        process=Mock()
        sleep=Mock()
        with self.assertRaises(KeyboardInterrupt):
            agent.serve(call,process,Mock(),sleep=sleep)
        self.assertEqual(process.call_count,2)
        sleep.assert_not_called()

if __name__=="__main__":
    unittest.main()
