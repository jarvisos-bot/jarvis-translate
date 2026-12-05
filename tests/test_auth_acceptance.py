import json
import sys
import unittest
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from auth_acceptance import assess, Phase


def trace(*stages):
    return [{'stage': stage, 'elapsed_ms': i * 100} for i, stage in enumerate(stages)]


START = ('attempt_started', 'socket_connect_returned', 'code_ready', 'handshake_observed')


class AuthAcceptanceTest(unittest.TestCase):
    def test_observed_fold5_trace_fails(self):
        data = json.loads((ROOT / 'docs/acceptance/observed-pairing-085.json').read_text())
        result = assess(data['events'], evidence_kind=data['evidence_kind'])
        self.assertEqual(Phase.FAILED, result.phase)
        self.assertEqual('Local termination before authenticated connection', result.reason)
        self.assertFalse(result.auth_passed)
        self.assertFalse(result.connection_usable)

    def test_handshake_is_not_authentication(self):
        result = assess(trace(*START), evidence_kind='synthetic')
        self.assertEqual(Phase.HANDSHAKE, result.phase)
        self.assertFalse(result.authenticated_observed)
        self.assertFalse(result.connection_usable)

    def test_complete_synthetic_flow_never_counts_as_live(self):
        result = assess(trace(*START, 'authenticated_connection', 'owner_confirmed'), evidence_kind='synthetic')
        self.assertEqual(Phase.CONFIRMED, result.phase)
        self.assertTrue(result.authenticated_observed and result.owner_confirmed)
        self.assertFalse(result.auth_passed)
        self.assertFalse(result.connection_usable)

    def test_missing_independent_confirmation(self):
        result = assess(trace(*START, 'authenticated_connection'), evidence_kind='synthetic')
        self.assertFalse(result.owner_confirmed)
        self.assertFalse(result.connection_usable)

    def test_termination_after_handshake(self):
        result = assess(trace(*START, 'local_disconnect_started', 'cleanup_complete', 'terminal'), evidence_kind='synthetic')
        self.assertEqual(Phase.FAILED, result.phase)

    def test_rejection_and_timeout_are_terminal(self):
        for event in ('server_rejected', 'rate_limited', 'expired', 'cancel_requested', 'official_client_rejected'):
            with self.subTest(event=event):
                self.assertEqual(Phase.FAILED, assess(trace(*START, event), evidence_kind='synthetic').phase)
                with self.assertRaises(ValueError):
                    assess(trace(*START, event, 'authenticated_connection'), evidence_kind='synthetic')

    def test_ended_connection_not_usable(self):
        result = assess(trace(*START, 'authenticated_connection', 'owner_confirmed', 'local_disconnect_started'), evidence_kind='synthetic')
        self.assertEqual(Phase.ENDED, result.phase)
        self.assertFalse(result.connection_usable)

    def test_rejects_out_of_order_or_raw_payload(self):
        with self.assertRaises(ValueError):
            assess(trace('attempt_started', 'authenticated_connection'), evidence_kind='synthetic')
        with self.assertRaises(ValueError):
            assess([{'stage':'attempt_started','elapsed_ms':0,'payload':'synthetic-private-data'}], evidence_kind='synthetic')

    def test_late_official_rejection_invalidates_confirmation(self):
        result = assess(trace(*START, 'authenticated_connection', 'owner_confirmed', 'official_client_rejected'), evidence_kind='synthetic')
        self.assertEqual(Phase.FAILED, result.phase)
        self.assertFalse(result.connection_usable)


if __name__ == '__main__':
    unittest.main()
