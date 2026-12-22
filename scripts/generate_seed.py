# -*- coding: utf-8 -*-
"""生成 database/seed.sql（确定性演示数据；时间相对执行时刻的 NOW()/CURDATE()）。

用法：python scripts/generate_seed.py
设计约束：
- 所有账号口令均为同一 BCrypt 哈希，明文不在 SQL 中；
- 订单、明细、任务、轨迹、状态日志与无人机/机队当前态保持一致；
- 固定 ID，便于自动化测试与 README 演示脚本引用。
"""
from __future__ import annotations

from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "database" / "seed.sql"

PWD_HASH = "$2a$10$VjNy/MrbcBiOMcgFjPu8XO.Im2UPcB25TT7pjzg73/4c5yXD3V.LG"


class Raw:
    def __init__(self, text: str):
        self.text = text


def q(v: Any) -> str:
    if v is None:
        return "NULL"
    if isinstance(v, Raw):
        return v.text
    if isinstance(v, bool):
        return "1" if v else "0"
    if isinstance(v, (int, float)):
        return str(v)
    return "'" + str(v).replace("\\", "\\\\").replace("'", "''") + "'"


def ins(table: str, cols: list[str], rows: list[list[Any]], comment: str = "") -> str:
    lines = []
    if comment:
        lines.append(f"-- {comment}")
    lines.append(f"INSERT INTO {table} ({', '.join(cols)}) VALUES")
    vals = []
    for r in rows:
        assert len(r) == len(cols), f"{table}: expected {len(cols)} values, got {len(r)}: {r}"
        vals.append("  (" + ", ".join(q(x) for x in r) + ")")
    lines.append(",\n".join(vals) + ";")
    return "\n".join(lines)


def rel(minutes: int) -> Raw:
    return Raw(f"DATE_SUB(NOW(), INTERVAL {minutes} MINUTE)")


def ts(day_offset: int, hhmmss: str) -> Raw:
    return Raw(f"TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL {day_offset} DAY), '{hhmmss}')")


def date_lit(day_offset: int, suffix: str) -> Raw:
    return Raw(f"CONCAT('{suffix[:2]}', DATE_FORMAT(DATE_SUB(CURDATE(), INTERVAL {day_offset} DAY), '%Y%m%d'), '{suffix[2:]}')")


def order_no(day_offset: int, seq: str) -> Raw:
    return date_lit(day_offset, f"WG{seq.zfill(4)}")


def task_no(seq: str) -> str:
    return f"DT-DEMO-{seq.zfill(4)}"


# ---------------------------------------------------------------------------
# 1. 用户 / 地址
# ---------------------------------------------------------------------------
users = [
    [1, "admin", "13900000000", PWD_HASH, "调度管理员", "ADMIN", "ACTIVE", Raw("DATE_SUB(NOW(), INTERVAL 30 DAY)")],
    [2, "merchant1", "13900000001", PWD_HASH, "云栈轻食店主", "MERCHANT", "ACTIVE", Raw("DATE_SUB(NOW(), INTERVAL 30 DAY)")],
    [3, "merchant2", "13900000002", PWD_HASH, "巷口热卤店主", "MERCHANT", "ACTIVE", Raw("DATE_SUB(NOW(), INTERVAL 30 DAY)")],
    [4, "customer1", "13800000001", PWD_HASH, "林小满", "CUSTOMER", "ACTIVE", Raw("DATE_SUB(NOW(), INTERVAL 30 DAY)")],
    [5, "customer2", "13800000002", PWD_HASH, "陈一航", "CUSTOMER", "ACTIVE", Raw("DATE_SUB(NOW(), INTERVAL 30 DAY)")],
]

addresses = [
    [1, 4, "林小满", "13800000001", "东区 3 号学生公寓 412 室", 700.00, 610.00, 1, Raw("DATE_SUB(NOW(), INTERVAL 20 DAY)")],
    [2, 4, "林小满", "13800000001", "图书馆南门 1 号取餐点", 520.00, 320.00, 0, Raw("DATE_SUB(NOW(), INTERVAL 19 DAY)")],
    [3, 5, "陈一航", "13800000002", "西区 7 号教学楼 208 室", 320.00, 760.00, 1, Raw("DATE_SUB(NOW(), INTERVAL 20 DAY)")],
    [4, 5, "陈一航", "13800000002", "西区体育馆北入口", 410.00, 830.00, 0, Raw("DATE_SUB(NOW(), INTERVAL 18 DAY)")],
    [5, 4, "林小满", "13800000001", "东区实验楼南门临时收货点", 900.00, 900.00, 0, Raw("DATE_SUB(NOW(), INTERVAL 10 DAY)")],
]

# ---------------------------------------------------------------------------
# 2. 商家 / 分类 / 菜品
# ---------------------------------------------------------------------------
merchants = [
    [1, 2, "云栈轻食·东区店", "林悦", "13900000001", "现做轻食碗与手作卷饼，校园东区无人机直达。", "东区食堂一层 A12 档口", 260.00, 430.00, "10:00-21:30", "/images/merchant-01.svg", "APPROVED", "资料齐全，同意入驻", 1, Raw("DATE_SUB(NOW(), INTERVAL 12 DAY)"), Raw("DATE_SUB(NOW(), INTERVAL 14 DAY)")],
    [2, 3, "巷口热卤·西区店", "周叔", "13900000002", "热卤现拌，待平台审核通过后上线。", "西区生活广场 B3 摊位", 610.00, 720.00, "11:00-22:00", "/images/merchant-02.svg", "PENDING", None, None, None, Raw("DATE_SUB(NOW(), INTERVAL 1 DAY)")],
]

categories = [
    [1, 1, "能量轻食碗", 1],
    [2, 1, "手作卷饼", 2],
    [3, 1, "鲜榨饮品", 3],
    [4, 2, "招牌热卤", 1],
    [5, 2, "卤味主食", 2],
    [6, 2, "解辣饮品", 3],
]

# id, merchant, category, name, desc, price, weight, image, status, audit, audit_remark, sales, created offset
dishes = [
    [1, 1, 1, "香煎鸡胸能量碗", "嫩煎鸡胸、糙米、时蔬与溏心蛋，高蛋白轻负担。", 26.80, 650, "/images/dish-01.svg", "ON_SALE", "APPROVED", None, 128],
    [2, 1, 1, "牛油果三文鱼碗", "三文鱼丁配牛油果、玉米与藜麦，清爽饱腹。", 38.00, 620, "/images/dish-02.svg", "ON_SALE", "APPROVED", None, 76],
    [3, 1, 2, "黑椒牛肉卷饼", "现炒黑椒牛肉与彩椒卷入全麦饼，肉香十足。", 22.50, 520, "/images/dish-03.svg", "ON_SALE", "APPROVED", None, 95],
    [4, 1, 2, "藤椒鸡丝卷饼", "微麻藤椒鸡丝配生菜，清新不腻。", 19.80, 480, "/images/dish-04.svg", "ON_SALE", "APPROVED", None, 67],
    [5, 1, 3, "羽衣甘蓝青柠汁", "羽衣甘蓝、青柠与苹果冷压，酸甜解腻。", 12.00, 350, "/images/dish-05.svg", "ON_SALE", "APPROVED", None, 44],
    [6, 1, 3, "厚切牛油果奶昔", "牛油果与酸奶现打，绵密香浓。", 16.80, 400, "/images/dish-06.svg", "ON_SALE", "APPROVED", None, 39],
    [7, 1, 1, "双人轻食拼盘", "双拼轻食碗与卷饼组合，适合两人分享。", 52.00, 1800, "/images/dish-07.svg", "ON_SALE", "APPROVED", None, 12],
    [8, 1, 1, "黑松露菌菇饭", "黑松露酱炒菌菇配杂粮饭，新品尝鲜。（待审核）", 29.90, 700, "/images/dish-08.svg", "OFF_SALE", "PENDING", None, 0],
    [9, 1, 2, "芝士焗红薯", "绵密红薯配马苏里拉芝士。", 15.80, 450, "/images/dish-09.svg", "OFF_SALE", "REJECTED", "图片与描述不符，请补充后重新提交", 0],
    [10, 2, 4, "招牌卤鸡腿", "老卤慢炖鸡腿，卤香入骨。（待商家审核通过）", 15.00, 500, "/images/dish-10.svg", "OFF_SALE", "PENDING", None, 0],
    [11, 2, 4, "香辣卤鸭翅", "香辣入味，越啃越香。", 16.00, 420, "/images/dish-11.svg", "OFF_SALE", "PENDING", None, 0],
    [12, 2, 5, "卤肉饭", "软糯卤肉配米饭与时蔬。", 21.00, 620, "/images/dish-12.svg", "OFF_SALE", "PENDING", None, 0],
    [13, 2, 6, "酸梅汤", "古法熬制，冰镇解辣。", 8.00, 350, "/images/dish-13.svg", "OFF_SALE", "PENDING", None, 0],
    [14, 2, 4, "卤味拼盘", "鸡腿、鸭翅、豆干与卤蛋拼盘。", 32.00, 900, "/images/dish-14.svg", "OFF_SALE", "PENDING", None, 0],
]

# ---------------------------------------------------------------------------
# 3. 机巢 / 无人机
# ---------------------------------------------------------------------------
nests = [
    [1, "NEST-EAST-01", "东区起飞点", "东区食堂屋顶机巢", 120.00, 380.00, 4, "ENABLED", "服务东区食堂及周边宿舍，演示主用机巢。", Raw("DATE_SUB(NOW(), INTERVAL 20 DAY)")],
    [2, "NEST-WEST-01", "西区起飞点", "西区生活广场机巢", 850.00, 350.00, 4, "ENABLED", "服务西区生活广场与教学楼。", Raw("DATE_SUB(NOW(), INTERVAL 20 DAY)")],
    [3, "NEST-LIB-01", "图书馆备用机巢", "图书馆北侧架空层机巢", 520.00, 180.00, 2, "DISABLED", "演示停用机巢：候选列表应提示机巢已停用。", Raw("DATE_SUB(NOW(), INTERVAL 20 DAY)")],
]

drones = [
    # id, code, model, nest, maxPayload, ratedEndurance, energyPer100, battery, status, currentLoad, currentTask, remark
    [1, "DRN-001", "翼航 W1", 1, 1500, 28, 2.50, 92.00, "STANDBY", 0, None, "东区待命主力机，电量充足。"],
    [2, "DRN-002", "翼航 W1", 2, 2000, 35, 2.50, 55.00, "STANDBY", 0, None, "西区待命机，适合中程与较重订单。"],
    [3, "DRN-003", "轻羽 L1", 1, 1500, 22, 2.50, 22.00, "STANDBY", 0, None, "低电量演示机：不满足安全余量。"],
    [4, "DRN-004", "重载 H2", 2, 600, 30, 2.50, 86.00, "STANDBY", 0, None, "轻载演示机：600g 最大载重。"],
    [5, "DRN-005", "翼航 W2", 1, 2200, 32, 2.50, 48.00, "CHARGING", 0, 2, "已送达订单 8，返航后正在充电。"],
    [6, "DRN-006", "翼航 W1", 2, 2000, 35, 2.50, 64.00, "DELIVERING", 1140, 1, "正在配送订单 7（演示轨迹中段）。"],
    [7, "DRN-007", "信鸽 S1", 3, 1600, 26, 2.50, 90.00, "STANDBY", 0, None, "位于已停用机巢，不可参与派单。"],
]

# ---------------------------------------------------------------------------
# 4. 订单（固定 ID；时间与任务/日志/轨迹对应）
# ---------------------------------------------------------------------------
# 收货地址快照：1=林小满 东区3号公寓(700,610)；2=图书馆南门(520,320)；
# 3=陈一航 西区7号教学楼(320,760)；4=陈一航 体育馆北入口(410,830)；5=林小满 东区实验楼(900,900)
ADDR = {
    1: ("林小满", "13800000001", "东区 3 号学生公寓 412 室", 700.00, 610.00),
    2: ("林小满", "13800000001", "图书馆南门 1 号取餐点", 520.00, 320.00),
    3: ("陈一航", "13800000002", "西区 7 号教学楼 208 室", 320.00, 760.00),
    4: ("陈一航", "13800000002", "西区体育馆北入口", 410.00, 830.00),
    5: ("林小满", "13800000001", "东区实验楼南门临时收货点", 900.00, 900.00),
}
MERCHANT = {
    1: ("云栈轻食·东区店", "东区食堂一层 A12 档口", 260.00, 430.00),
    2: ("巷口热卤·西区店", "西区生活广场 B3 摊位", 610.00, 720.00),
}
DISH = {d[0]: d for d in dishes}

# 订单定义：id, 日期偏移(0=今日), customer, merchant, address, items[(dishId,qty)], status, offsets, remark, extra
orders_def: list[dict[str, Any]] = [
    dict(id=1, day=0, c=4, m=1, a=1, items=[(1, 1), (5, 1)], status="WAIT_ACCEPT", remark="少放辣，谢谢", rel={"created": 8}),
    dict(id=2, day=0, c=5, m=1, a=3, items=[(3, 2), (6, 1)], status="ACCEPTED", remark="送到教学楼东门", rel={"created": 22, "accepted": 18}),
    dict(id=3, day=0, c=4, m=1, a=1, items=[(1, 1)], status="READY", remark="请尽快送达", rel={"created": 35, "accepted": 30, "ready": 12}),
    dict(id=4, day=0, c=5, m=1, a=3, items=[(4, 1), (5, 1)], status="READY", remark="饮料要冰的", rel={"created": 28, "accepted": 24, "ready": 10}),
    dict(id=5, day=0, c=4, m=1, a=5, items=[(7, 1)], status="READY", remark="双人餐，配送距离较远", rel={"created": 20, "accepted": 17, "ready": 9}),
    dict(id=6, day=0, c=5, m=1, a=3, items=[(7, 2)], status="READY", remark="社团聚餐，两份拼盘", rel={"created": 16, "accepted": 14, "ready": 7}),
    dict(id=7, day=0, c=5, m=1, a=3, items=[(2, 1), (3, 1)], status="DELIVERING", remark="放教学楼门口取餐架", rel={"created": 45, "accepted": 41, "ready": 31, "assigned": 16, "delivering": 12}),
    dict(id=8, day=0, c=4, m=1, a=1, items=[(3, 1), (5, 1)], status="DELIVERED", remark="不要香菜", rel={"created": 85, "accepted": 80, "ready": 68, "assigned": 54, "delivering": 46, "delivered": 26}),
    dict(id=9, day=0, c=5, m=1, a=3, items=[(1, 1)], status="COMPLETED", remark=None, rel={"created": 180, "accepted": 176, "ready": 168, "assigned": 155, "delivering": 150, "delivered": 136, "completed": 128}),
    dict(id=10, day=3, c=5, m=1, a=3, items=[(5, 1)], status="CANCELLED", remark=None, abs={"created": "15:20:00", "cancelled": "15:28:00"}, cancel="行程有变，主动取消"),
    dict(id=11, day=1, c=4, m=1, a=2, items=[(5, 1)], status="EXCEPTION", remark="图书馆取餐", abs={"created": "14:00:00", "accepted": "14:05:00", "ready": "14:15:00", "exception": "14:22:00"}, exception="商家出餐设备临时故障，待确认恢复", recoverable=1),
    dict(id=12, day=1, c=4, m=1, a=1, items=[(1, 1), (5, 1)], status="COMPLETED", remark="昨天午餐", abs={"created": "12:10:00", "accepted": "12:20:00", "ready": "12:35:00", "assigned": "12:45:00", "delivering": "12:50:00", "delivered": "13:00:00", "completed": "13:08:00"}),
    dict(id=13, day=2, c=5, m=1, a=3, items=[(3, 2)], status="COMPLETED", remark=None, abs={"created": "11:30:00", "accepted": "11:40:00", "ready": "11:55:00", "assigned": "12:10:00", "delivering": "12:20:00", "delivered": "12:35:00", "completed": "12:43:00"}),
    dict(id=14, day=3, c=4, m=1, a=2, items=[(2, 1)], status="COMPLETED", remark=None, abs={"created": "17:30:00", "accepted": "17:40:00", "ready": "17:55:00", "assigned": "18:10:00", "delivering": "18:20:00", "delivered": "18:32:00", "completed": "18:40:00"}),
    dict(id=15, day=4, c=5, m=1, a=4, items=[(4, 1), (6, 1)], status="COMPLETED", remark="体育馆门口", abs={"created": "11:40:00", "accepted": "11:50:00", "ready": "12:05:00", "assigned": "12:20:00", "delivering": "12:30:00", "delivered": "12:42:00", "completed": "12:50:00"}),
    dict(id=16, day=5, c=4, m=1, a=1, items=[(7, 1)], status="COMPLETED", remark=None, abs={"created": "12:00:00", "accepted": "12:08:00", "ready": "12:20:00", "assigned": "12:32:00", "delivering": "12:40:00", "delivered": "12:54:00", "completed": "13:02:00"}),
    dict(id=17, day=6, c=5, m=1, a=3, items=[(5, 1)], status="CANCELLED", remark=None, abs={"created": "16:00:00", "cancelled": "16:06:00"}, cancel="临时有事，申请取消"),
]

ORDERS_COLS = [
    "id", "order_no", "customer_id", "merchant_id", "request_id", "receiver_name", "receiver_phone",
    "receiver_address", "receiver_x", "receiver_y", "pickup_name", "pickup_address", "pickup_x", "pickup_y",
    "product_amount", "delivery_fee", "total_amount", "total_weight_grams", "remark", "status", "pay_status",
    "payment_no", "paid_at", "refund_no", "cancel_reason", "exception_reason", "exception_recoverable",
    "accepted_at", "ready_at", "assigned_at", "delivering_at", "delivered_at", "completed_at", "cancelled_at", "exception_at", "created_at",
]

order_rows: list[list[Any]] = []
order_item_rows: list[list[Any]] = []
order_items_created: dict[int, Raw] = {}
order_times: dict[int, dict[str, Any]] = {}
item_id = 0

for od in orders_def:
    oid = od["id"]
    day = od["day"]
    cust = od["c"]
    mer = od["m"]
    ad = ADDR[od["a"]]
    mp = MERCHANT[mer]
    items = []
    product = 0.0
    weight = 0
    for dish_id, qty in od["items"]:
        d = DISH[dish_id]
        unit = float(d[5])
        w = int(d[6])
        sub = round(unit * qty, 2)
        product = round(product + sub, 2)
        weight += w * qty
        items.append((dish_id, d[3], d[7], unit, qty, w, sub))
    total = round(product, 2)

    # timestamps
    times: dict[str, Any] = {}
    if day == 0:
        times["created"] = rel(od["rel"]["created"])
        for k in ("accepted", "ready", "assigned", "delivering", "delivered", "completed", "cancelled", "exception"):
            if k in od["rel"]:
                times[k] = rel(od["rel"][k])
    else:
        for k, tm in od["abs"].items():
            times[k] = ts(day, tm)
    order_times[oid] = times
    created = times["created"]
    order_items_created[oid] = created

    order_rows.append([
        oid, order_no(day, str(oid)), cust, mer, None,
        ad[0], ad[1], ad[2], ad[3], ad[4], mp[0], mp[1], mp[2], mp[3],
        product, 0.00, total, weight, od.get("remark"), od["status"], "SIMULATED_PAID",
        f"PAY-DEMO-{oid:04d}", created,
        (f"REFUND-DEMO-{oid:04d}" if od["status"] in ("CANCELLED", "EXCEPTION") and od.get("cancel") else None),
        od.get("cancel"), od.get("exception"), 1 if od.get("recoverable") else 0,
        times.get("accepted"), times.get("ready"), times.get("assigned"), times.get("delivering"),
        times.get("delivered"), times.get("completed"), times.get("cancelled"), times.get("exception"),
        created,
    ])
    for (dish_id, name, image, unit, qty, w, sub) in items:
        item_id += 1
        order_item_rows.append([item_id, oid, dish_id, name, image, unit, qty, w, sub, created])

# ---------------------------------------------------------------------------
# 5. 配送任务与轨迹（仅订单 7、8 为活跃任务；订单 9、12–16 为历史完成）
# ---------------------------------------------------------------------------
# task: id, no, order, drone, nest, status, times dict, cancel/exception reason
tasks = [
    dict(id=1, no="DT-DEMO-0001", o=7, d=6, n=2, status="DELIVERING", day=0, rel={"created": 16, "started": 12}),
    dict(id=2, no="DT-DEMO-0002", o=8, d=5, n=1, status="CHARGING", day=0, rel={"created": 54, "started": 46, "delivered": 26, "returned": 18}),
    dict(id=3, no="DT-DEMO-0003", o=9, d=5, n=1, status="COMPLETED", day=0, rel={"created": 155, "started": 150, "delivered": 136, "returned": 130, "completed": 122}),
    dict(id=4, no="DT-DEMO-0004", o=12, d=5, n=1, status="COMPLETED", day=1, abs={"created": "12:45:00", "started": "12:50:00", "delivered": "13:00:00", "returned": "13:06:00", "completed": "13:12:00"}),
    dict(id=5, no="DT-DEMO-0005", o=13, d=6, n=2, status="COMPLETED", day=2, abs={"created": "12:10:00", "started": "12:20:00", "delivered": "12:35:00", "returned": "12:45:00", "completed": "12:53:00"}),
    dict(id=6, no="DT-DEMO-0006", o=14, d=6, n=2, status="COMPLETED", day=3, abs={"created": "18:10:00", "started": "18:20:00", "delivered": "18:32:00", "returned": "18:38:00", "completed": "18:46:00"}),
    dict(id=7, no="DT-DEMO-0007", o=15, d=5, n=1, status="COMPLETED", day=4, abs={"created": "12:20:00", "started": "12:30:00", "delivered": "12:42:00", "returned": "12:48:00", "completed": "12:56:00"}),
    dict(id=8, no="DT-DEMO-0008", o=16, d=1, n=1, status="COMPLETED", day=5, abs={"created": "12:32:00", "started": "12:40:00", "delivered": "12:54:00", "returned": "13:00:00", "completed": "13:08:00"}),
]

task_cols = ["id", "task_no", "order_id", "drone_id", "nest_id", "status", "created_at", "started_at", "delivered_at", "returned_at", "completed_at", "cancelled_at", "cancel_reason", "exception_reason"]
task_rows = []
task_times: dict[int, dict[str, Any]] = {}
for t in tasks:
    tt: dict[str, Any] = {}
    if t["day"] == 0:
        for k, m in t["rel"].items():
            tt[k] = rel(m)
    else:
        for k, tm in t["abs"].items():
            tt[k] = ts(t["day"], tm)
    task_times[t["id"]] = tt
    task_rows.append([t["id"], t["no"], t["o"], t["d"], t["n"], t["status"], tt.get("created"), tt.get("started"), tt.get("delivered"), tt.get("returned"), tt.get("completed"), tt.get("cancelled"), t.get("cancel"), t.get("exception")])


def build_route(nest: tuple[float, float], pickup: tuple[float, float], receiver: tuple[float, float]):
    """与契约 §3.4 一致：leg1 4 等分 5 点；leg2 6 等分 7 点；leg3 5 等分 6 点；共 16 点。"""
    def interp(a, b, segments):
        return [(round(a[0] + (b[0] - a[0]) * i / segments, 2), round(a[1] + (b[1] - a[1]) * i / segments, 2)) for i in range(segments + 1)]

    l1 = interp(nest, pickup, 4)
    l2 = interp(pickup, receiver, 6)
    l3 = interp(receiver, nest, 5)
    pts = []
    for i, p in enumerate(l1):
        pts.append((p[0], p[1], "NEST" if i == 0 else ("PICKUP" if i == len(l1) - 1 else "WAYPOINT")))
    for i, p in enumerate(l2[1:], start=1):
        pts.append((p[0], p[1], "DELIVERY" if i == len(l2) - 1 else "WAYPOINT"))
    for i, p in enumerate(l3[1:], start=1):
        pts.append((p[0], p[1], "NEST" if i == len(l3) - 1 else "WAYPOINT"))
    assert len(pts) == 16
    return pts


nest_xy = {n[0]: (float(n[4]), float(n[5])) for n in nests}
nest_name = {n[0]: n[2] for n in nests}
trace_rows = []
trace_id = 0

for tid, prefix, rec_info in [
    (1, 9, [("assigned", 5), ("started", 4)]),
    (2, 16, [("assigned", 5), ("started", 4), ("landed", 2), ("returned", 5)]),
]:
    t = next(x for x in tasks if x["id"] == tid)
    o = next(x for x in orders_def if x["id"] == t["o"])
    ad = ADDR[o["a"]]
    mp = MERCHANT[o["m"]]
    route = build_route(nest_xy[t["n"]], (mp[2], mp[3]), (ad[3], ad[4]))
    seq = 0
    # prefix counts: task1 [5,4]; task2 [5,4,2,5] (landed is 2, returned 5)
    for (key, count) in rec_info:
        if key == "assigned":
            at = task_times[tid]["created"]
        elif key == "started":
            at = task_times[tid]["started"]
        elif key == "landed":
            at = rel(30)  # 开始降落/降至收货点的中间时刻
        else:
            at = task_times[tid]["returned"]
        for _ in range(count):
            if seq >= prefix:
                break
            x, y, kind = route[seq]
            label = nest_name[t["n"]] if kind == "NEST" and seq == 0 else (mp[0] if kind == "PICKUP" else ("收货点" if kind == "DELIVERY" else None))
            trace_id += 1
            trace_rows.append([trace_id, t["o"], tid, t["d"], seq + 1, x, y, kind, label, at])
            seq += 1
    assert seq == prefix, (tid, seq, prefix)

# ---------------------------------------------------------------------------
# 6. 评价
# ---------------------------------------------------------------------------
reviews = [
    [1, 9, 5, 1, 5, "鸡肉很嫩，杂粮饭也香；无人机 12 分钟就送到了，包装完好。", "准时送达,包装完好", rel(127)],
    [2, 12, 4, 1, 4, "分量足，轻食碗清爽不腻，取餐点安排合理。", "分量足,准时送达", ts(1, "13:10:00")],
    [3, 13, 5, 1, 4, "牛肉卷饼很香，送达时温度刚好。", "味道不错,准时送达", ts(2, "12:40:00")],
]

# ---------------------------------------------------------------------------
# 7. 异常记录
# ---------------------------------------------------------------------------
exceptions = [
    [1, 11, None, None, "READY", "商家出餐设备临时故障，待确认恢复", 1, "OPEN", None, None, None, ts(1, "14:22:00")],
]

# ---------------------------------------------------------------------------
# 8. 订单状态流转日志（供时间线展示；运行时 DRONE/TASK 日志由状态服务写入）
# ---------------------------------------------------------------------------
logs: list[list[Any]] = []


def add_log(oid: int, frm: str | None, to: str, event: str, operator: int, role: str, remark: str, at: Any):
    logs.append(["ORDER", oid, oid, frm, to, event, operator, role, remark, at])


def created_log(od):
    oid = od["id"]
    add_log(oid, None, "WAIT_ACCEPT", "ORDER_CREATED", od["c"], "CUSTOMER", "创建订单并完成模拟支付", order_times[oid]["created"])


for od in orders_def:
    oid = od["id"]
    t = order_times[oid]
    created_log(od)
    if "accepted" in t:
        add_log(oid, "WAIT_ACCEPT", "ACCEPTED", "ORDER_ACCEPTED", 2, "MERCHANT", "商家接单", t["accepted"])
    if "ready" in t:
        add_log(oid, "ACCEPTED", "READY", "ORDER_READY", 2, "MERCHANT", "商家上报出餐，进入待派队列", t["ready"])
    if "assigned" in t:
        remark = {7: "自动派单：DRN-006", 8: "自动派单：DRN-005", 9: "自动派单：DRN-005", 12: "自动派单：DRN-005", 13: "自动派单：DRN-006", 14: "自动派单：DRN-006", 15: "自动派单：DRN-005", 16: "自动派单：DRN-001"}.get(oid, "派单成功")
        add_log(oid, "READY", "ASSIGNED", "ORDER_DISPATCHED", 1, "ADMIN", remark, t["assigned"])
    if "delivering" in t:
        add_log(oid, "ASSIGNED", "DELIVERING", "DELIVERY_STARTED", 1, "ADMIN", "装餐完成，无人机起飞", t["delivering"])
    if "delivered" in t:
        add_log(oid, "DELIVERING", "DELIVERED", "ORDER_DELIVERED", 1, "ADMIN", "无人机降落并确认送达", t["delivered"])
    if "completed" in t:
        add_log(oid, "DELIVERED", "COMPLETED", "ORDER_CONFIRMED", od["c"], "CUSTOMER", "消费者确认收货", t["completed"])
    if "exception" in t:
        add_log(oid, "READY", "EXCEPTION", "ORDER_EXCEPTION", 1, "ADMIN", od["exception"], t["exception"])
    if "cancelled" in t:
        add_log(oid, "WAIT_ACCEPT", "CANCELLED", "ORDER_CANCELLED", od["c"], "CUSTOMER", od["cancel"], t["cancelled"])

# ---------------------------------------------------------------------------
# 输出 SQL
# ---------------------------------------------------------------------------
parts: list[str] = []
parts.append("""-- =====================================================================
-- 翼递 WingGo · 演示种子数据（由 scripts/generate_seed.py 生成，请勿手工改数值）
-- 统一演示口令：WingGo@2026；库内只存 BCrypt 哈希，不存明文。
-- 重复执行：先清空业务表，再按固定 ID 插入。时间相对执行时刻，便于看板“今日/近7日”。
-- 订单/任务/轨迹/异常/状态日志相互对应；演示脚本见 README 与 docs/06_测试报告.md。
-- =====================================================================
USE winggo;
SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;
DELETE FROM status_transition_log;
DELETE FROM delivery_exception;
DELETE FROM review;
DELETE FROM trace_point;
DELETE FROM delivery_task;
DELETE FROM order_item;
DELETE FROM orders;
DELETE FROM drone;
DELETE FROM drone_nest;
DELETE FROM dish;
DELETE FROM dish_category;
DELETE FROM merchant;
DELETE FROM consumer_address;
DELETE FROM sys_user;
SET FOREIGN_KEY_CHECKS = 1;
""")
parts.append(ins("sys_user", ["id", "username", "phone", "password_hash", "nickname", "role", "status", "created_at"], users, "用户：1 管理员 + 2 商家（1 已通过/1 待审核）+ 2 消费者"))
parts.append(ins("consumer_address", ["id", "user_id", "receiver_name", "phone", "address_detail", "x", "y", "is_default", "created_at"], addresses, "消费者地址"))
parts.append(ins("merchant", ["id", "owner_user_id", "shop_name", "contact_name", "contact_phone", "description", "address_detail", "pickup_x", "pickup_y", "business_hours", "logo_url", "status", "audit_remark", "audited_by", "audited_at", "created_at"], merchants, "商家/入驻申请"))
parts.append(ins("dish_category", ["id", "merchant_id", "name", "sort_order"], categories, "菜品分类"))
dish_rows = []
for i, d in enumerate(dishes, start=1):
    dish_rows.append([d[0], d[1], d[2], d[3], d[4], d[5], d[6], d[7], d[8], d[9], d[10], d[11], 0, Raw("DATE_SUB(NOW(), INTERVAL 10 DAY)")])
parts.append(ins("dish", ["id", "merchant_id", "category_id", "name", "description", "price", "weight_grams", "image_url", "status", "audit_status", "audit_remark", "sales_count", "deleted", "created_at"], dish_rows, "菜品：已通过商家 7 个可售 + 1 待审核 + 1 已驳回；待审核商家 5 个待审核"))
parts.append(ins("drone_nest", ["id", "code", "name", "location_name", "x", "y", "capacity", "status", "remark", "created_at"], nests, "机巢：2 启用 + 1 停用"))
drone_rows = []
for d in drones:
    drone_rows.append([d[0], d[1], d[2], d[3], d[4], d[5], d[6], d[7], d[8], d[9], d[10], d[11], 0, Raw("DATE_SUB(NOW(), INTERVAL 10 DAY)")])
parts.append(ins("drone", ["id", "code", "model", "nest_id", "max_payload_grams", "rated_endurance_minutes", "energy_per_100_units", "battery_percent", "status", "current_load_grams", "current_task_id", "remark", "version", "created_at"], drone_rows, "无人机 7 架：正常、低电量、轻载、充电、配送中、停用机巢"))
parts.append(ins("orders", ORDERS_COLS, order_rows, "订单 17 单：WAIT_ACCEPT/ACCEPTED/READY×4/DELIVERING/DELIVERED/COMPLETED×6/CANCELLED×2/EXCEPTION"))
parts.append(ins("order_item", ["id", "order_id", "dish_id", "dish_name", "dish_image", "unit_price", "quantity", "weight_grams", "subtotal", "created_at"], order_item_rows, "订单明细与菜品快照"))
parts.append(ins("delivery_task", task_cols, task_rows, "配送任务：1 配送中 + 1 充电中 + 6 历史完成"))
parts.append(ins("trace_point", ["id", "order_id", "task_id", "drone_id", "seq", "x", "y", "point_type", "label", "recorded_at"], trace_rows, "已走轨迹：任务1 已走 9/16 点；任务2 已走 16/16 点"))
parts.append(ins("review", ["id", "order_id", "user_id", "merchant_id", "rating", "content", "tags", "created_at"], reviews, "评价：3 条（均分 4.33）"))
parts.append(ins("delivery_exception", ["id", "order_id", "task_id", "drone_id", "stage", "reason", "recoverable", "status", "resolution", "resolved_by", "resolved_at", "created_at"], exceptions, "异常记录：订单 11（READY 阶段异常，可恢复）"))
parts.append(ins("status_transition_log", ["resource_type", "resource_id", "order_id", "from_status", "to_status", "event", "operator_id", "operator_role", "remark", "created_at"], logs, "订单状态流转日志（时间线数据源）"))
parts.append("""
-- 自检（只读查询；人工执行 seed 后可查看）
-- SELECT 'users' AS item, COUNT(*) AS n FROM sys_user UNION ALL SELECT 'merchants', COUNT(*) FROM merchant
-- UNION ALL SELECT 'dishes', COUNT(*) FROM dish UNION ALL SELECT 'orders', COUNT(*) FROM orders
-- UNION ALL SELECT 'tasks', COUNT(*) FROM delivery_task UNION ALL SELECT 'trace_points', COUNT(*) FROM trace_point;
""")

OUT.write_text("\n\n".join(parts) + "\n", encoding="utf-8")
print(f"Wrote {OUT} ({OUT.stat().st_size} bytes)")
print(f"users={len(users)} addresses={len(addresses)} merchants={len(merchants)} dishes={len(dishes)} nests={len(nests)} drones={len(drones)} orders={len(order_rows)} items={len(order_item_rows)} tasks={len(task_rows)} traces={len(trace_rows)} reviews={len(reviews)} logs={len(logs)}")
