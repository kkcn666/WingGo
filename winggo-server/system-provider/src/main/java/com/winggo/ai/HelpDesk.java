package com.winggo.ai;

import com.winggo.common.*;
import com.winggo.service.*;
import com.winggo.vo.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;

/** M-11. The model never chooses a tool, a resource owner, or a navigation target. */
@Service
@RequiredArgsConstructor
class HelpDesk {
    private final OrderService orders;
    private final DishService dishes;
    private final MerchantService shops;
    private final ReviewService reviews;
    private final DeliveryFlowService delivery;
    private final DashboardService dashboard;
    private final JdbcTemplate db;

    record Card(String type, Long id, String title, String detail) {}
    record Answer(String text, List<Card> cards) {
        Answer(String text, Card... cards) { this(text, List.of(cards)); }
    }

    List<String> suggestions(UserPrincipal u) {
        if (u.isAdmin()) return List.of("为什么推荐这架无人机？", "哪些设备电量不足？", "有哪些异常？", "生成今日运营简报");
        if (u.isMerchant()) return List.of("有几单待接？", "今天卖得怎么样？", "顾客常提什么问题？", "帮我写菜品介绍");
        return List.of("我的订单到哪了？", "20元内有什么午餐？", "现在能取消吗？", "怎么改地址？");
    }

    Answer resolve(UserPrincipal u, String q, Long id) {
        if (u.isMerchant() && (!"APPROVED".equals(u.getMerchantStatus()) || u.getMerchantId() == null))
            return new Answer("店铺通过审核后可查询经营数据。", new Card("shop", null, "店铺信息", "查看审核进度"));
        // Always check even if the question doesn't eventually need the selected order.
        OrderDetailVO order = id == null ? null : orders.getOrderDetail(id);
        if (q.matches("(?s).*(代我|帮我|直接|立即)(取消|退款|派单|起飞|审核|删除|修改|操作).*"))
            return new Answer("我只能查询和解释。请打开原页面核对条件并自行确认，当前没有执行任何操作。",
                    new Card(u.isAdmin() ? "dispatch" : u.isMerchant() ? "work" : "orders", null, "查看业务页面", "操作需本人确认"));
        if (u.isCustomer()) return customer(q, order);
        if (u.isMerchant()) return merchant(u, q);
        if (u.isAdmin()) return admin(q, order);
        throw new BusinessException(ErrorCode.ROLE_FORBIDDEN);
    }

    private Answer customer(String q, OrderDetailVO order) {
        if (q.matches("(?s).*地址.*"))
            return new Answer("在「我的 → 收货地址」维护地址，下单前在结算页选择。修改地址簿不会更改已提交的订单。",
                    new Card("address", null, "收货地址", "管理地址簿"));
        if (q.matches("(?s).*(订单|哪了|到哪|配送|进度|轨迹|取消|退款|取餐|飞到).*")) {
            if (order == null) {
                var list = orders.listCustomerOrders(1, 5, null, null).getItems();
                if (list.isEmpty()) return new Answer("暂时没有订单。", new Card("home", null, "去点餐", "浏览在售菜单"));
                if (list.size() > 1) return choose(list, "select");
                order = orders.getOrderDetail(list.get(0).getId());
            }
            var track = orders.getTracking(order.getId());
            String detail = track.getPhaseLabel() + (" · 模拟进度 " + track.getProgressPercent() + "%");
            String msg = "订单目前为「" + order.getStatusLabel() + "」。"
                    + (order.getAvailableActions().isCancel() ? "可在详情页确认取消。" : "当前不能自行取消。")
                    + (order.getRefundNo() != null ? "已有模拟退款记录。" : "暂无模拟退款记录。");
            return new Answer(msg, new Card("order", order.getId(), order.getMerchantName(), detail));
        }
        if (q.matches("(?s).*(吃|菜|元|餐|推荐|商家|店铺|预算).*")) {
            var budget = Pattern.compile("(\\d{1,6}(?:\\.\\d{1,2})?)\\s*(?:元|块|以内|以下|之内)").matcher(q);
            BigDecimal limit = budget.find() ? new BigDecimal(budget.group(1)) : null;
            var stores = shops.listPublicMerchants().stream().limit(5).toList();
            if (q.matches(".*(商家|店铺).*")) return new Answer("当前可浏览的商家（最多五家）",
                    stores.stream().map(s -> new Card("home", null, s.getShopName(), "查看菜单")).toList());
            var preferences = List.of("牛肉","鸡肉","鸡腿","米饭","面","素","鱼","粥","奶茶").stream().filter(q::contains).toList();
            var items = stores.stream().flatMap(s -> dishes.publicMenu(s.getId()).getDishes().stream())
                    .filter(d -> limit == null || d.getPrice().compareTo(limit) <= 0)
                    .filter(d -> preferences.isEmpty() || preferences.stream().anyMatch(d.getName()::contains))
                    .sorted(Comparator.comparing(DishVO::getPrice)).limit(4)
                    .map(d -> new Card("dish", d.getId(), d.getName(), d.getMerchantName() + " · ¥" + d.getPrice())).toList();
            return new Answer(items.isEmpty() ? "前五家商家的在售菜单中没有匹配项，试试调整预算或口味。" :
                    "按在售单价从低到高选了这些，配送费另计。忌口及配料请向商家核实。", items);
        }
        return null;
    }

    private Answer choose(List<OrderSummaryVO> list, String type) {
        return new Answer("请先选择要咨询的订单，以下最多显示五笔。", list.stream().limit(5)
                .map(o -> new Card(type, o.getId(), o.getMerchantName() + " · " + o.getStatusLabel(), o.getOrderNo())).toList());
    }

    private Answer merchant(UserPrincipal u, String q) {
        if (q.matches("(?s).*(待接|接单|订单|出餐).*")) {
            var pending = orders.listMerchantOrders(1, 4, "WAIT_ACCEPT", null, null);
            return new Answer("本店当前有 " + pending.getTotal() + " 笔待接订单。",
                    new Card("work", null, "接单工作台", "查看与处理订单"));
        }
        if (q.matches("(?s).*(评价|反馈|顾客|问题).*")) {
            var rows = reviews.merchantReviews(1, 20).getItems();
            var topics = new ArrayList<String>();
            for (String topic : List.of("口味","包装","配送","分量","温度","速度","服务")) {
                long count = rows.stream().filter(r -> (r.getContent() + " " + r.getTags()).contains(topic)).count();
                if (count > 0) topics.add(topic + " " + count + " 条");
            }
            return new Answer("本店最近 " + rows.size() + " 条评价中，" +
                    (topics.isEmpty() ? "暂未识别到常见主题。" : String.join("、", topics) + "。关键词出现次数不代表投诉次数。"),
                    new Card("shop", null, "店铺信息", "查看评价摘要"));
        }
        if (q.matches("(?s).*(卖得|经营|收入|销量|营业|统计|今天).*")) {
            var stats = db.queryForMap("""
                    SELECT COUNT(*) n, COUNT(CASE WHEN status='COMPLETED' THEN 1 END) finished,
                    COALESCE(SUM(CASE WHEN status='COMPLETED' THEN total_amount ELSE 0 END),0) amount
                    FROM orders WHERE merchant_id=? AND created_at>=CURDATE() AND created_at<CURDATE()+INTERVAL 1 DAY
                    """, u.getMerchantId());
            return new Answer("本店今日创建 " + stats.get("n") + " 单，其中已完成 " + stats.get("finished") + " 单。",
                    new Card("work", null, "模拟营业额 ¥" + stats.get("amount"), "今日创建且已完成的订单总额，含配送费"));
        }
        return null;
    }

    private Answer admin(String q, OrderDetailVO order) {
        if (q.matches("(?s).*(推荐|派单|候选|排序|调度|无人机).*") && !q.contains("电量")) {
            if (order == null) {
                var pending = orders.dispatchPending();
                if (pending.isEmpty()) return new Answer("没有待派单订单。没有历史快照时无法还原已派单排名。",
                        new Card("dispatch", null, "调度中心", "查看当前任务"));
                if (pending.size() > 1) return choose(pending, "candidate");
                order = orders.getOrderDetail(pending.get(0).getId());
            }
            if (!"READY".equals(order.getStatus())) return new Answer("该订单当前不在待派单阶段，没有当时的候选快照，无法还原历史排名。");
            var result = delivery.candidates(order.getId());
            var cards = result.getCandidates().stream().filter(c -> Boolean.TRUE.equals(c.getEligible()))
                    .sorted(Comparator.comparing(CandidateVO::getRank)).limit(3)
                    .map(c -> new Card("dispatch", result.getOrderId(), "第 " + c.getRank() + " 名 · " + c.getDroneCode(),
                            "取餐距离 " + c.getDistanceToPickup() + " · 电量 " + c.getBatteryPercent() + "% · 可载 " + c.getRemainingPayloadGrams() + "g")).toList();
            return new Answer("当前可用 " + result.getEligibleCount() + " 架。先检查待命状态、机巢启用、剩余载重和往返电量，再按取餐距离升序、电量降序、设备主键升序排序。WebGPU 余量排序只用于展示，派单以后端为准。", cards);
        }
        if (q.matches("(?s).*(电量|设备|机队).*")) {
            var cards = db.query("SELECT code,battery_percent FROM drone WHERE battery_percent<30 ORDER BY battery_percent,id LIMIT 5",
                    (r,i) -> new Card("fleet", null, r.getString(1), "电量 " + r.getBigDecimal(2) + "%"));
            return new Answer("按看板口径筛选低于 30% 的设备，" + (cards.isEmpty() ? "暂无记录。" : "最多列出五架。派单另需核算往返能耗。"), cards);
        }
        if (q.contains("审核")) return new Answer("当前审核队列",
                new Card("merchants", null, "待审商家", shops.adminList(1, 1, "PENDING", null).getTotal() + " 家"),
                new Card("dishes", null, "待审菜品", dishes.adminDishes(1, 1, null, "PENDING", null, null).getTotal() + " 项"));
        if (q.contains("异常")) {
            var rows = orders.listAdminOrders(1, 5, null, "EXCEPTION", null, null, null, null);
            return new Answer("当前有 " + rows.getTotal() + " 笔异常订单。原因请以详情页记录为准。",
                    new Card("adminOrders", null, "订单总览", "筛选异常状态"));
        }
        if (q.matches("(?s).*(简报|运营|趋势|看板|统计|订单).*")) {
            var board = dashboard.overview();
            var s = board.getOverview();
            return new Answer("今日新增 " + s.getTodayOrders() + " 单，模拟营业额 ¥" + s.getTodaySimulatedTurnover()
                    + "。平台累计完成 " + s.getCompletedOrders() + " 单。",
                    new Card("dashboard", null, "订单趋势", "查看数据看板"));
        }
        return null;
    }
}
