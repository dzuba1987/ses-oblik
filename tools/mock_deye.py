#!/usr/bin/env python3
"""Local stand-in for Deye Cloud OpenAPI, to try the app without a real station.

    python3 tools/mock_deye.py            # listens on :8765
    In a debug build set «Сервер API» to http://10.0.2.2:8765/v1.0 (emulator → host).

The first /station/list call answers code 2101019 to exercise the re-login path.
"""
import hashlib
import json
import math
import random
from datetime import date, datetime, timedelta
from http.server import BaseHTTPRequestHandler, HTTPServer

TOKEN = "mock-token"
PASSWORD_HASH = hashlib.sha256(b"test").hexdigest()
state = {"expired_once": False}


def day_values(d: date) -> dict:
    rnd = random.Random(d.toordinal())
    gen = round(rnd.uniform(4, 22), 1)
    cons = round(rnd.uniform(9, 16), 1)
    sold = round(max(0.0, gen - cons * 0.5) * rnd.uniform(0.3, 0.8), 1)
    bought = round(rnd.uniform(1, 9), 1)
    return dict(year=d.year, month=d.month, day=d.day, generationValue=gen, consumptionValue=cons,
                gridValue=sold, purchaseValue=bought, chargeValue=round(gen * 0.2, 1), dischargeValue=round(gen * 0.18, 1))


def frames(d: date) -> list:
    out = []
    start = datetime(d.year, d.month, d.day)
    now = datetime.now()
    for i in range(288):
        t = start + timedelta(minutes=5 * i)
        if t > now:
            break
        night = t.hour >= 23 or t.hour < 7
        watts = 900 if night else 250 + 200 * math.sin(i / 9)
        out.append({"timeStamp": int(t.timestamp()), "purchasePower": round(watts, 1)})
    return out


class Handler(BaseHTTPRequestHandler):
    def reply(self, payload: dict, status: int = 200):
        body = json.dumps({"success": True, "code": "1000000", "msg": "success", **payload}).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def fail(self, code: str, msg: str):
        body = json.dumps({"success": False, "code": code, "msg": msg}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        req = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))) or b"{}")
        path = self.path.split("?")[0]
        print(path, req, flush=True)
        if path.endswith("/account/token"):
            if req.get("password") != PASSWORD_HASH:
                return self.fail("2101006", "wrong password (mock accepts «test»)")
            return self.reply({"accessToken": TOKEN, "expiresIn": "5183999"})
        if self.headers.get("Authorization") != f"Bearer {TOKEN}":
            return self.reply({}, status=401)
        if path.endswith("/station/list"):
            if not state["expired_once"]:
                state["expired_once"] = True
                return self.fail("2101019", "token expired")
            return self.reply({"total": 1, "stationList": [{"id": 4242, "name": "Дім (mock)"}]})
        if path.endswith("/station/latest"):
            return self.reply({"batterySOC": 76, "generationPower": 2350, "consumptionPower": 870,
                               "gridPower": 1100, "purchasePower": 0, "chargePower": 380, "dischargePower": 0})
        if path.endswith("/station/history"):
            start = date.fromisoformat(req["startAt"])
            if req.get("granularity") == 1:
                return self.reply({"stationDataItems": frames(start)})
            end = date.fromisoformat(req["endAt"])
            days = [start + timedelta(n) for n in range((end - start).days) if start + timedelta(n) <= date.today()]
            return self.reply({"stationDataItems": [day_values(d) for d in days]})
        self.fail("404", "unknown path")


if __name__ == "__main__":
    HTTPServer(("0.0.0.0", 8765), Handler).serve_forever()
