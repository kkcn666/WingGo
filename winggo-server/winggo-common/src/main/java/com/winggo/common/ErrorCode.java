package com.winggo.common;

import lombok.Getter;

/**
 * 翼递 WingGo 统一错误码。
 *
 * <p>错误码按业务分段（10xxx 通用 / 20xxx 认证 / 30xxx 权限 / 40xxx 商家菜品 / 41xxx 地址 /
 * 50xxx 订单 / 60xxx 派单 / 70xxx 机队 / 80xxx 配送 / 90xxx 评价），HTTP 状态随错误码给出。
 * 契约中已冻结的错误码语义不得改变；允许沿分段新增更细错误码。</p>
 */
@Getter
public enum ErrorCode {

    // ---------- 通用 10xxx ----------
    BAD_REQUEST(10000, "请求错误", 400),
    VALIDATION_FAILED(10001, "参数校验失败", 400),
    API_NOT_FOUND(10002, "接口不存在", 404),
    DATA_CONFLICT(10003, "数据冲突，请稍后重试", 409),
    INTERNAL_ERROR(10004, "系统内部错误，请稍后重试", 500),
    METHOD_NOT_ALLOWED(10005, "请求方法不允许", 405),
    JSON_PARSE_ERROR(10006, "请求体 JSON 解析失败", 400),

    // ---------- 认证 20xxx ----------
    UNAUTHORIZED(20000, "未登录，请先登录", 401),
    TOKEN_INVALID(20001, "登录令牌无效，请重新登录", 401),
    TOKEN_EXPIRED(20002, "登录令牌已过期，请重新登录", 401),
    BAD_CREDENTIALS(20003, "账号或密码错误", 401),
    ACCOUNT_DISABLED(20004, "账号已停用", 403),
    USERNAME_EXISTS(20005, "用户名已存在", 409),
    PHONE_EXISTS(20006, "手机号已注册", 409),
    OLD_PASSWORD_WRONG(20007, "原密码错误", 400),
    USER_NOT_FOUND(20008, "用户不存在", 404),

    // ---------- 权限 30xxx ----------
    FORBIDDEN(30000, "无权限访问", 403),
    DATA_FORBIDDEN(30001, "无权访问该数据", 403),
    ROLE_FORBIDDEN(30002, "当前角色无权访问该接口", 403),

    // ---------- 商家 / 菜品 40xxx ----------
    MERCHANT_NOT_FOUND(40000, "商家不存在", 404),
    MERCHANT_NOT_APPROVED(40001, "商家未通过审核，暂不可经营", 403),
    MERCHANT_APPLICATION_EXISTS(40002, "已有待审核或已通过的入驻申请", 409),
    MERCHANT_AUDIT_STATUS_INVALID(40003, "入驻申请当前状态不可审核", 409),
    MERCHANT_REJECT_REMARK_REQUIRED(40004, "驳回入驻申请必须填写原因", 400),
    CATEGORY_NOT_FOUND(40005, "分类不存在", 404),
    CATEGORY_NAME_EXISTS(40006, "分类名称已存在", 409),
    CATEGORY_HAS_DISHES(40007, "分类下存在菜品，不可删除", 409),
    DISH_NOT_FOUND(40008, "菜品不存在或不可售", 404),
    DISH_AUDIT_STATUS_INVALID(40010, "菜品当前状态不可审核", 409),
    DISH_REJECT_REMARK_REQUIRED(40011, "驳回菜品必须填写原因", 400),
    DISH_NOT_APPROVED(40013, "未通过审核的菜品不可上架", 409),
    CATEGORY_NOT_BELONG_TO_MERCHANT(40014, "分类不属于当前商家", 403),
    MERCHANT_SHOP_NAME_EXISTS(40016, "店铺名称已存在", 409),

    // ---------- 地址 41xxx ----------
    ADDRESS_NOT_FOUND(41000, "地址不存在", 404),
    ADDRESS_LIMIT_REACHED(41001, "地址数量已达上限（最多 20 条）", 409),

    // ---------- 订单 50xxx ----------
    ORDER_NOT_FOUND(50000, "订单不存在", 404),
    ORDER_STATUS_INVALID(50001, "订单状态不允许该操作", 409),
    ORDER_ITEMS_EMPTY(50002, "订单明细为空", 400),
    DISH_NOT_SELLABLE(50003, "菜品不可售", 409),
    CROSS_MERCHANT_ORDER(50004, "一次下单仅支持同一商家", 400),
    ADDRESS_INVALID(50005, "收货地址无效或不属于当前用户", 400),
    ORDER_CANCEL_NOT_ALLOWED(50006, "当前状态不可取消订单", 409),
    ORDER_EXCEPTION_NOT_ALLOWED(50007, "当前状态不可登记异常", 409),
    NO_OPEN_EXCEPTION(50008, "没有待处理异常", 409),
    EXCEPTION_NOT_RECOVERABLE(50009, "当前异常不可恢复为待派单", 409),
    ORDER_ALREADY_CONFIRMED(50010, "订单已确认收货", 409),
    QUANTITY_INVALID(50011, "商品数量非法（须为 1–99）", 400),

    // ---------- 派单 60xxx ----------
    DISPATCH_NO_CANDIDATE(60000, "无满足条件的无人机", 409),
    DISPATCH_ORDER_NOT_READY(60001, "订单不是待派单状态", 409),
    DISPATCH_IN_PROGRESS(60002, "派单处理中，请稍后重试", 409),
    DISPATCH_CONFLICT(60003, "派单并发冲突，请重试", 409),
    DRONE_NOT_ELIGIBLE(60004, "所选无人机不满足派单条件", 409),
    CANDIDATE_DRONE_NOT_FOUND(60006, "候选无人机不存在", 404),

    // ---------- 机队 70xxx ----------
    NEST_NOT_FOUND(70000, "机巢不存在", 404),
    NEST_CODE_EXISTS(70001, "机巢编号已存在", 409),
    NEST_NAME_EXISTS(70002, "机巢名称已存在", 409),
    NEST_IN_USE(70003, "机巢仍被无人机或配送任务引用，不可删除", 409),
    NEST_CAPACITY_FULL(70005, "机巢容量已满", 409),
    NEST_CAPACITY_TOO_SMALL(70006, "机巢容量不能小于当前无人机数量", 409),
    DRONE_NOT_FOUND(70010, "无人机不存在", 404),
    DRONE_CODE_EXISTS(70011, "无人机编号已存在", 409),
    DRONE_IN_USE(70012, "无人机存在配送任务历史，不可删除", 409),
    DRONE_RUNNING_NEST_CHANGE(70015, "运行中的无人机不可更换所属机巢", 409),

    // ---------- 配送 80xxx ----------
    TASK_NOT_FOUND(80000, "配送任务不存在", 404),
    TASK_ADVANCE_NOT_ALLOWED(80001, "当前任务状态不支持该推进动作", 409),
    DELIVERY_STATE_CONFLICT(80002, "配送状态并发冲突，请刷新后重试", 409),
    ORDER_NO_ACTIVE_TASK(80003, "订单没有活跃配送任务", 409),

    // ---------- 评价 90xxx ----------
    REVIEW_ALREADY_EXISTS(90000, "订单已评价，不可重复评价", 409),
    REVIEW_NOT_ALLOWED(90001, "仅已完成订单可评价", 409),
    REVIEW_RATING_INVALID(90002, "评分须为 1–5", 400);

    /** 业务错误码。 */
    private final int code;

    /** 默认中文提示。 */
    private final String message;

    /** 对应 HTTP 状态码。 */
    private final int httpStatus;

    ErrorCode(int code, String message, int httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}
