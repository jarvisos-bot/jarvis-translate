"""Pure deterministic route ranking; not a deployed JarvisAI scheduler.
Only fresh, approved candidates with measured timing estimates can be selected.
No network calls, credentials, or AI tokens are consumed by this module.
"""
from dataclasses import dataclass
import math

@dataclass(frozen=True)
class Candidate:
    name: str
    available: bool
    approved: bool
    capabilities: frozenset[str]
    observed_at: float
    warm: bool
    load_seconds: float
    queue_seconds: float
    network_seconds: float
    bytes_per_second: float
    realtime_factor: float
    local: bool = False
    battery_ok: bool = True
    thermal_ok: bool = True
    model_installed: bool = True

@dataclass(frozen=True)
class Job:
    capability: str
    audio_seconds: float
    input_bytes: int
    foreground: bool
    latency_budget: float = 30.0

def rank(job, candidates, now, max_age=15.0):
    if not all(math.isfinite(v) and v>=0 for v in (job.audio_seconds,job.input_bytes,job.latency_budget,max_age)):
        raise ValueError('Invalid job timing')
    ranked=[]; excluded={}
    for c in candidates:
        if not c.approved:reason='not_approved'
        elif not c.available:reason='unavailable'
        elif not math.isfinite(c.observed_at) or now-c.observed_at>max_age or c.observed_at>now+1:reason='stale_health'
        elif job.capability not in c.capabilities:reason='unsupported_model'
        elif c.local and (not job.foreground or not c.battery_ok or not c.thermal_ok or not c.model_installed):reason='local_constraints'
        elif not all(math.isfinite(v) and v>=0 for v in (c.load_seconds,c.queue_seconds,c.network_seconds,c.bytes_per_second,c.realtime_factor)) or (not c.local and c.bytes_per_second<=0):reason='missing_measurement'
        else:
            transfer=0.0 if c.local else job.input_bytes/c.bytes_per_second
            eta=c.queue_seconds+c.network_seconds+transfer+(0 if c.warm else c.load_seconds)+job.audio_seconds*c.realtime_factor
            ranked.append((eta,c.name));continue
        excluded[c.name]=reason
    ranked.sort(key=lambda item:(item[0],item[1]))
    return {'ordered':[{'name':name,'eta_seconds':round(eta,3),'within_budget':eta<=job.latency_budget} for eta,name in ranked], 'excluded':excluded}


def next_route(plan, attempted, remaining_seconds):
    """Re-rank fresh health before calling; never retry an already failed route."""
    for route in plan['ordered']:
        if route['name'] not in attempted and route['eta_seconds']<=remaining_seconds:
            return route['name']
    return None
