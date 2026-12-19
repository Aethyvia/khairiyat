#!/usr/bin/env python3
"""Passes texts and calls between two running emulators, so the app can be tested end to end.

Emulators only deliver to each other when you dial the bare port ("5556"), but the app uses full
numbers (+15555215556). This watches each emulator's sent texts and outgoing calls and replays
them on the other one, from the sender's full number.

Run:  python3 tools/emu_relay.py            (Ctrl+C to stop)
Env:  ADB=path to adb (default: the Windows SDK adb under WSL), PORTS=5554,5556
"""
import os, re, subprocess, sys, time

ADB = os.environ.get("ADB", "/mnt/c/Users/Nope/AppData/Local/Android/Sdk/platform-tools/adb.exe")
PORTS = [p.strip() for p in os.environ.get("PORTS", "5554,5556").split(",")]


def adb(port, *args):
    r = subprocess.run([ADB, "-s", f"emulator-{port}", *args], capture_output=True, text=True, encoding="utf-8", errors="replace")
    return r.stdout


def number(port):
    return f"+1555521{port}"


ROW = re.compile(r"_id=(\d+), address=(.*?), body=(.*), date=\d+$")


def sent(port):
    """Sent texts as (id, address, body), oldest first."""
    out = adb(port, "shell", "content", "query", "--uri", "content://sms/sent", "--projection", "_id:address:body:date")
    rows = []
    for line in out.splitlines():
        m = ROW.search(line)
        if m:
            rows.append((int(m.group(1)), m.group(2), m.group(3)))
    return sorted(rows)


def call_state(port):
    """0 idle, 1 ringing, 2 in a call."""
    m = re.search(r"mCallState=(\d)", adb(port, "shell", "dumpsys", "telephony.registry"))
    return int(m.group(1)) if m else 0


CALL = re.compile(r"_id=(\d+), number=(.*?), type=2")


def dialled(port):
    """Outgoing calls in the call log as (id, number). The emulator ends them at once, but logs them."""
    out = adb(port, "shell", "content", "query", "--uri", "content://call_log/calls", "--projection", "_id:number:type")
    return sorted((int(m.group(1)), m.group(2)) for m in map(CALL.search, out.splitlines()) if m)


def target(address, sender):
    digits = re.sub(r"\D", "", address)
    return next((p for p in PORTS if p != sender and digits.endswith(p)), None)


def main():
    last = {p: max([r[0] for r in sent(p)], default=0) for p in PORTS}
    last_call = {p: max([c[0] for c in dialled(p)], default=0) for p in PORTS}
    ringing = {}  # port ringing -> (caller number, when it started)
    print(f"Relaying between {', '.join(number(p) for p in PORTS)}. Ctrl+C to stop.", flush=True)
    while True:
        for p in PORTS:
            for i, address, body in sent(p):
                if i <= last[p]:
                    continue
                last[p] = i
                to = target(address, p)
                if to:
                    adb(to, "emu", "sms", "send", number(p), body)
                    print(f"text {number(p)} -> {number(to)}: {body}", flush=True)
            for i, dialled_number in dialled(p):
                if i <= last_call[p]:
                    continue
                last_call[p] = i
                to = target(dialled_number, p)
                if to:
                    adb(to, "emu", "gsm", "call", number(p))
                    ringing[to] = (number(p), time.time())
                    print(f"call {number(p)} -> {number(to)} (rings for up to 30 s)", flush=True)
        # Stop ringing after 30 s if nobody answered; an answered call is left alone.
        for to, (caller, since) in list(ringing.items()):
            state = call_state(to)
            if state == 1 and time.time() - since > 30:
                adb(to, "emu", "gsm", "cancel", caller)
                print(f"call {caller} -> {number(to)} not answered", flush=True)
                del ringing[to]
            elif state != 1 and time.time() - since > 3:
                del ringing[to]
        time.sleep(1.5)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        sys.exit(0)
