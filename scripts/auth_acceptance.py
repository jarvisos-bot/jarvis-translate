"""Offline verifier of sanitised authentication lifecycle evidence.

This module does not initiate an account link, load credentials, connect to a
service or change access. Synthetic results are never live acceptance evidence.
"""
from dataclasses import dataclass
from enum import Enum


class Phase(str, Enum):
    IDLE = 'idle'
    STARTED = 'started'
    SOCKET = 'socket'
    CODE_READY = 'code_ready'
    HANDSHAKE = 'handshake_observed'
    AUTHENTICATED = 'authenticated'
    CONFIRMED = 'owner_confirmed'
    ENDED = 'ended'
    FAILED = 'failed'


@dataclass(frozen=True)
class Assessment:
    phase: Phase
    authenticated_observed: bool
    owner_confirmed: bool
    reason: str
    live: bool

    @property
    def auth_passed(self):
        return self.live and self.authenticated_observed and self.owner_confirmed and self.phase not in (Phase.FAILED, Phase.IDLE)

    @property
    def connection_usable(self):
        return self.auth_passed and self.phase == Phase.CONFIRMED


# Fixed categories only; an unrecognised stage is invalid, not an assertion of
# authenticated access. No raw event bodies or account information accepted.
AUXILIARY = frozenset({'storage_ready', 'client_initialised', 'channel_ready', 'code_request_started'})
FAILURES = frozenset({'server_rejected', 'rate_limited', 'expired', 'cancel_requested', 'interrupted', 'connection_failed', 'request_failed', 'pairing_failed', 'official_client_rejected'})
TRANSITIONS = {
    (Phase.IDLE, 'attempt_started'): Phase.STARTED,
    (Phase.STARTED, 'socket_connect_returned'): Phase.SOCKET,
    (Phase.SOCKET, 'code_ready'): Phase.CODE_READY,
    (Phase.CODE_READY, 'handshake_observed'): Phase.HANDSHAKE,
    (Phase.HANDSHAKE, 'authenticated_connection'): Phase.AUTHENTICATED,
    (Phase.AUTHENTICATED, 'owner_confirmed'): Phase.CONFIRMED,
}


def assess(events, *, evidence_kind):
    if evidence_kind not in ('synthetic', 'observed_diagnostic'):
        raise ValueError('Unsupported evidence type')
    live = evidence_kind == 'observed_diagnostic'
    phase = Phase.IDLE
    authenticated = confirmed = False
    reason = 'No attempt'
    last_ms = -1
    # Observational verifier, not a live client or automatic release approval.
    # Future independent authenticated/owner-confirmed evidence must be supplied
    # by an approved adapter; the existing diagnostic client emits neither.
    for event in events:
        if not isinstance(event, dict) or set(event) != {'stage', 'elapsed_ms'}:
            raise ValueError('Invalid event shape')
        stage, ms = event['stage'], event['elapsed_ms']
        if not isinstance(stage, str) or type(ms) is not int or not last_ms <= ms <= 180000 or ms < 0:
            raise ValueError('Invalid timing or stage')
        last_ms = ms
        if phase in (Phase.FAILED, Phase.ENDED):
            if stage in ('cleanup_complete', 'terminal', 'local_disconnect_started'):
                continue
            # A late official rejection invalidates an earlier apparent success.
            if stage in FAILURES:
                phase, reason = Phase.FAILED, stage
                continue
            raise ValueError('Event after terminal phase')
        if stage in FAILURES:
            phase, reason = Phase.FAILED, stage
        elif stage in AUXILIARY and phase in (Phase.STARTED, Phase.SOCKET):
            continue
        elif stage in ('local_disconnect_started', 'cleanup_complete', 'terminal'):
            if phase == Phase.HANDSHAKE:
                reason = 'Local termination before authenticated connection'
                phase = Phase.FAILED
            elif phase != Phase.CONFIRMED:
                reason = 'Connection ended before complete confirmation'
                phase = Phase.FAILED
            else:
                phase, reason = Phase.ENDED, 'Authentication confirmed; connection ended'
        elif (phase, stage) in TRANSITIONS:
            phase = TRANSITIONS[phase, stage]
            if phase == Phase.AUTHENTICATED:
                authenticated = True
            elif phase == Phase.CONFIRMED:
                confirmed = True
            reason = phase.value
        else:
            raise ValueError('Unexpected event transition')
    return Assessment(phase, authenticated, confirmed, reason, live)
