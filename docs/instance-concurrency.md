# Instance concurrency: what the engine supports

This note states what the rootless engine supports when more than one instance
is involved, and what the app does about it.

## What the engine code supports

The rootless engine (`app/src/main/cpp/helper/rootless_server.cpp`) keeps its
instances in a map keyed by instance id. Each instance has its own:

- instance directory (`instances/<id>/` with `rootless/rootfs`, `rootless/data`,
  `rootless/run`, `rootless/logs`, `instance.lock`, and `shared/vinefb`);
- display/audio/binder helper processes (`vine_wl`, `vine_pulse`, `binderd`,
  `kumquat` when GPU mode is on), with sockets under that instance's own
  `rootless/run/`;
- start/stop state, lock file, and logs.

`start <instance> <path>` refuses only a second start of the **same** instance
(`instance is already running`). There is no global "one guest" lock in the
engine. So the code is written per instance and could in principle run two
guests at once.

## What is actually known

No test has ever run two rootless guests at the same time on a phone. Every
published build was used with one guest at a time. Two guests on one unrooted
phone share RAM, CPU, binder, GPU and storage bandwidth, and none of that has
been measured or verified.

## What the app does

Zeal does not claim two guests run at once. The app serializes starts:

- `StartQueue` (`app/src/main/java/com/zeal/app/domain/StartQueue.kt`) allows
  one active instance slot.
- A start while another instance is active sets the new instance to Stopped and
  shows one plain sentence: "The engine runs one guest at a time. <name> is
  queued and will start when <active> stops."
- When the active instance stops or fails, the next queued instance starts.
- Starting a second instance does not kill the first one. Stopping or
  restarting an instance only sends `stop`/`kill` for that instance id.
- Each instance has its own log under `instances/<id>/rootless/logs/`
  (`prepare.log`, `init.log`, `binderd.log`, `vine_wl.log`, `vine_pulse.log`,
  ...); the instance's GSI diagnostics screen shows that instance's log tail.

The limits page and `LIMITS.md` both say "one guest at a time" for this reason.

## What would be needed to run two at once

On-phone testing of two instances with separate display connections, memory
measurement under load, and a decision about whether the engine's per-instance
host processes and `vm.max_map_count`/memory limits hold. Until then, queueing
is the honest behaviour.
