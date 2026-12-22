# -*- coding: utf-8 -*-
"""独立派单判定 oracle：直接读取 MySQL 演示数据并按契约 §3.3 计算候选，供联调核对。

用法（先执行 schema/seed）：
  python scripts/oracle_dispatch.py
输出 READY 订单 3/4/5/6 的候选、原因与推荐顺序；不修改数据库。
"""
from __future__ import annotations

import csv
import math
import os
import subprocess
from decimal import Decimal, ROUND_HALF_UP

MYSQL = os.environ.get("WINGGO_MYSQL", r"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe")
HOST = os.environ.get("WINGGO_DB_HOST", "127.0.0.1")
PORT = os.environ.get("WINGGO_DB_PORT", "3307")
USER = os.environ.get("WINGGO_DB_USER", "winggo")
PASSWORD = os.environ.get("WINGGO_DB_PASSWORD", "WingGoDb@2026")
DB = os.environ.get("WINGGO_DB_NAME", "winggo")

CFG = dict(per100=2.5, takeoff=2.0, landing=1.5, safety=8.0)


def query(sql: str) -> list[dict[str, str]]:
    args = [MYSQL, f"--host={HOST}", f"--port={PORT}", f"--user={USER}", f"--password={PASSWORD}", "--default-character-set=utf8mb4", "--batch", "--raw", "-D", DB, "-e", sql]
    out = subprocess.check_output(args, stderr=subprocess.DEVNULL).decode("utf-8")
    rows = list(csv.reader(out.splitlines(), delimiter="\t"))
    if not rows:
        return []
    head = rows[0]
    return [dict(zip(head, r)) for r in rows[1:]]


def D(v) -> float:
    return float(Decimal(str(v)))


def r1(v: float) -> float:
    return float(Decimal(str(v)).quantize(Decimal("0.1"), rounding=ROUND_HALF_UP))


def r2(v: float) -> float:
    return float(Decimal(str(v)).quantize(Decimal("0.01"), rounding=ROUND_HALF_UP))


def dist(a, b) -> float:
    return math.hypot(a[0] - b[0], a[1] - b[1])


def main():
    orders = query("SELECT id,order_no,status,pickup_x,pickup_y,receiver_x,receiver_y,total_weight_grams FROM orders WHERE status='READY' ORDER BY id")
    nests = {int(n["id"]): n for n in query("SELECT id,name,x,y,status FROM drone_nest")}
    drones = query("SELECT id,code,model,nest_id,max_payload_grams,battery_percent,status,current_load_grams FROM drone ORDER BY id")
    for o in orders:
        pickup = (D(o["pickup_x"]), D(o["pickup_y"]))
        recv = (D(o["receiver_x"]), D(o["receiver_y"]))
        weight = int(o["total_weight_grams"])
        cands = []
        print(f"\n== READY 订单 {o['id']} {o['order_no']} | 重量 {weight}g ==")
        for dr in drones:
            nest = nests[int(dr["nest_id"])]
            nxy = (D(nest["x"]), D(nest["y"]))
            d_np = dist(nxy, pickup)
            d_pd = dist(pickup, recv)
            d_dn = dist(recv, nxy)
            out_energy = r1(CFG["takeoff"] + CFG["per100"] * (d_np + d_pd) / 100 + CFG["landing"])
            ret_energy = r1(CFG["per100"] * d_dn / 100)
            req = r1(out_energy + ret_energy + CFG["safety"])
            reasons = []
            if dr["status"] != "STANDBY":
                reasons.append(f"状态非待命（{dr['status']}）")
            if nest["status"] != "ENABLED":
                reasons.append("机巢已停用")
            if D(dr["battery_percent"]) < req:
                reasons.append(f"电量不足：需 {req:.2f}%，当前 {D(dr['battery_percent']):.2f}%")
            if int(dr["current_load_grams"]) + weight > int(dr["max_payload_grams"]):
                reasons.append(f"载重不足：当前载重 {dr['current_load_grams']}g + 订单 {weight}g > 最大载重 {dr['max_payload_grams']}g")
            elig = not reasons
            cands.append(dict(drone=dr["code"], drone_id=int(dr["id"]), eligible=elig, dist=r2(d_np), req=req, reasons=reasons, batt=D(dr["battery_percent"])))
        elig = sorted([c for c in cands if c["eligible"]], key=lambda c: (c["dist"], -c["batt"], c["drone_id"]))
        for i, c in enumerate(elig, 1):
            c["rank"] = i
        for c in cands:
            print(f"  {c['drone']}: {'ELIGIBLE#' + str(c.get('rank')) if c['eligible'] else 'INELIGIBLE'} | 到店 {c['dist']:.2f} | 需 {c['req']:.2f}% | " + "；".join(c["reasons"]))
        print("  推荐：" + (" → ".join(c["drone"] for c in elig) if elig else "无候选（DISPATCH_NO_CANDIDATE）"))


if __name__ == "__main__":
    main()
