package com.winggo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.winggo.common.BusinessException;
import com.winggo.common.ErrorCode;
import com.winggo.common.NumUtil;
import com.winggo.common.PageResult;
import com.winggo.common.PageUtils;
import com.winggo.common.TimeUtil;
import com.winggo.common.UserContext;
import com.winggo.common.UserPrincipal;
import com.winggo.common.enums.AuditStatus;
import com.winggo.common.enums.DishStatus;
import com.winggo.common.enums.Role;
import com.winggo.dto.MerchantDtos;
import com.winggo.entity.Dish;
import com.winggo.entity.Merchant;
import com.winggo.entity.Review;
import com.winggo.entity.SysUser;
import com.winggo.mapper.DishMapper;
import com.winggo.mapper.MerchantMapper;
import com.winggo.mapper.ReviewMapper;
import com.winggo.mapper.SysUserMapper;
import com.winggo.vo.MerchantVO;

import lombok.RequiredArgsConstructor;

/**
 * 商家服务：公开商家查询、入驻申请/审核、商家资料维护。
 *
 * <p>规则：一个用户至多一个商家档案；本人 PENDING/APPROVED 再申请 → 40002；
 * 本人 REJECTED 允许重提并更新原记录；店铺重名 → 40016；仅 PENDING 可审核；
 * 驳回必须填原因；审核通过时事务内把 owner 角色置 MERCHANT；PUT profile 仅 APPROVED 可改。</p>
 */
@Service
@RequiredArgsConstructor
public class MerchantService {

    private static final Pattern PHONE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");

    private final MerchantMapper merchantMapper;
    private final SysUserMapper sysUserMapper;
    private final DishMapper dishMapper;
    private final ReviewMapper reviewMapper;
    private final CacheService cacheService;

    /**
     * 公开商家列表（仅 APPROVED，按 id 升序，含评分/评价数/可售菜品数）。
     *
     * @return 商家列表
     */
    public List<MerchantVO> listPublicMerchants() {
        List<Merchant> merchants = merchantMapper.selectList(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getStatus, AuditStatus.APPROVED.name())
                .orderByAsc(Merchant::getId));
        return buildMerchantVOs(merchants);
    }

    /**
     * 公开商家详情（非 APPROVED 按不存在处理 → 404/40000）。
     *
     * @param merchantId 商家 id
     * @return 商家 VO
     */
    public MerchantVO getPublicMerchant(Long merchantId) {
        Merchant merchant = merchantMapper.selectById(merchantId);
        if (merchant == null || !AuditStatus.APPROVED.name().equals(merchant.getStatus())) {
            throw new BusinessException(ErrorCode.MERCHANT_NOT_FOUND);
        }
        return buildMerchantVOs(List.of(merchant)).get(0);
    }

    /**
     * 查询当前用户的入驻申请/商家档案（无则返回 null）。
     *
     * @return 商家 VO 或 null
     */
    public MerchantVO getMyApplication() {
        UserPrincipal principal = UserContext.requireUser();
        Merchant merchant = merchantMapper.selectOne(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getOwnerUserId, principal.getUserId()).last("LIMIT 1"));
        return merchant == null ? null : buildMerchantVOs(List.of(merchant)).get(0);
    }

    /**
     * 提交/重新提交商家入驻申请（D-01）。
     *
     * @param request 申请请求
     * @return 商家 VO（PENDING）
     */
    @Transactional
    public MerchantVO submitApplication(MerchantDtos.MerchantApplicationRequest request) {
        UserPrincipal principal = UserContext.requireUser();
        if (principal.isAdmin() || (!principal.isCustomer() && !principal.isMerchant())) {
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN, "仅消费者或已有被驳回申请的商家可提交入驻申请");
        }
        Merchant existing = merchantMapper.selectOne(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getOwnerUserId, principal.getUserId()).last("LIMIT 1"));
        if (existing != null) {
            if (AuditStatus.PENDING.name().equals(existing.getStatus())
                    || AuditStatus.APPROVED.name().equals(existing.getStatus())) {
                throw new BusinessException(ErrorCode.MERCHANT_APPLICATION_EXISTS);
            }
            if (!AuditStatus.REJECTED.name().equals(existing.getStatus())) {
                throw new BusinessException(ErrorCode.MERCHANT_APPLICATION_EXISTS);
            }
        } else if (!principal.isCustomer()) {
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN, "仅消费者可提交商家入驻申请");
        }

        String shopName = requireText(request.getShopName(), "店铺名称", 80);
        String contactName = requireText(request.getContactName(), "联系人", 50);
        String contactPhone = requirePhone(request.getContactPhone());
        String addressDetail = requireText(request.getAddressDetail(), "取餐地址", 255);
        String businessHours = requireText(request.getBusinessHours(), "营业时间", 80);
        String description = optionalText(request.getDescription(), "店铺简介", 255);
        String logoUrl = optionalNullable(request.getLogoUrl(), "Logo 地址", 255);
        BigDecimal pickupX = coordinate(request.getPickupX(), "pickupX");
        BigDecimal pickupY = coordinate(request.getPickupY(), "pickupY");

        // 店铺名唯一（排除自己）
        LambdaQueryWrapper<Merchant> dupWrapper = new LambdaQueryWrapper<Merchant>().eq(Merchant::getShopName, shopName);
        if (existing != null) {
            dupWrapper.ne(Merchant::getId, existing.getId());
        }
        if (merchantMapper.selectCount(dupWrapper) > 0) {
            throw new BusinessException(ErrorCode.MERCHANT_SHOP_NAME_EXISTS);
        }

        try {
            if (existing == null) {
                Merchant merchant = new Merchant();
                merchant.setOwnerUserId(principal.getUserId());
                merchant.setShopName(shopName);
                merchant.setContactName(contactName);
                merchant.setContactPhone(contactPhone);
                merchant.setDescription(description);
                merchant.setAddressDetail(addressDetail);
                merchant.setPickupX(pickupX);
                merchant.setPickupY(pickupY);
                merchant.setBusinessHours(businessHours);
                merchant.setLogoUrl(logoUrl);
                merchant.setStatus(AuditStatus.PENDING.name());
                merchant.setAuditRemark(null);
                merchant.setAuditedBy(null);
                merchant.setAuditedAt(null);
                merchantMapper.insert(merchant);
                return buildMerchantVOs(List.of(merchantMapper.selectById(merchant.getId()))).get(0);
            }
            merchantMapper.update(null, new LambdaUpdateWrapper<Merchant>()
                    .eq(Merchant::getId, existing.getId())
                    .set(Merchant::getShopName, shopName)
                    .set(Merchant::getContactName, contactName)
                    .set(Merchant::getContactPhone, contactPhone)
                    .set(Merchant::getDescription, description)
                    .set(Merchant::getAddressDetail, addressDetail)
                    .set(Merchant::getPickupX, pickupX)
                    .set(Merchant::getPickupY, pickupY)
                    .set(Merchant::getBusinessHours, businessHours)
                    .set(Merchant::getLogoUrl, logoUrl)
                    .set(Merchant::getStatus, AuditStatus.PENDING.name())
                    .set(Merchant::getAuditRemark, null)
                    .set(Merchant::getAuditedBy, null)
                    .set(Merchant::getAuditedAt, null));
            return buildMerchantVOs(List.of(merchantMapper.selectById(existing.getId()))).get(0);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.MERCHANT_SHOP_NAME_EXISTS);
        }
    }

    /**
     * 管理员分页查询商家/入驻申请（D-03）。
     *
     * @param page    页码
     * @param size    每页条数
     * @param status  审核状态（可选）
     * @param keyword 关键字（店名/联系人/联系电话，可选）
     * @return 分页商家
     */
    public PageResult<MerchantVO> adminList(Integer page, Integer size, String status, String keyword) {
        PageUtils.PageParam p = PageUtils.normalize(page, size);
        LambdaQueryWrapper<Merchant> wrapper = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            String s = status.trim();
            if (!AuditStatus.isValid(s)) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "status 非法，仅支持 PENDING/APPROVED/REJECTED");
            }
            wrapper.eq(Merchant::getStatus, s);
        }
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            wrapper.and(w -> w.like(Merchant::getShopName, k)
                    .or().like(Merchant::getContactName, k)
                    .or().like(Merchant::getContactPhone, k));
        }
        wrapper.orderByDesc(Merchant::getId);
        Page<Merchant> result = merchantMapper.selectPage(new Page<>(p.page(), p.size()), wrapper);
        return PageResult.of(buildMerchantVOs(result.getRecords()), result.getTotal(), p.page(), p.size());
    }

    /**
     * 管理员查看商家详情（D-04）。
     *
     * @param id 商家 id
     * @return 商家 VO
     */
    public MerchantVO adminGet(Long id) {
        Merchant merchant = merchantMapper.selectById(id);
        if (merchant == null) {
            throw new BusinessException(ErrorCode.MERCHANT_NOT_FOUND);
        }
        return buildMerchantVOs(List.of(merchant)).get(0);
    }

    /**
     * 管理员审核入驻申请（D-05）：仅 PENDING 可审；驳回必填原因；通过时把 owner 角色置 MERCHANT。
     *
     * @param id      商家 id
     * @param request 审核请求
     * @return 审核后的商家 VO
     */
    @Transactional
    public MerchantVO audit(Long id, MerchantDtos.AuditRequest request) {
        UserPrincipal admin = UserContext.requireUser();
        Merchant merchant = merchantMapper.selectById(id);
        if (merchant == null) {
            throw new BusinessException(ErrorCode.MERCHANT_NOT_FOUND);
        }
        if (!AuditStatus.PENDING.name().equals(merchant.getStatus())) {
            throw new BusinessException(ErrorCode.MERCHANT_AUDIT_STATUS_INVALID);
        }
        boolean approved = Boolean.TRUE.equals(request.getApproved());
        String remark = request.getRemark() == null ? null : request.getRemark().trim();
        if (!approved && (remark == null || remark.isEmpty())) {
            throw new BusinessException(ErrorCode.MERCHANT_REJECT_REMARK_REQUIRED);
        }
        if (remark != null && remark.length() > 255) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "审核意见最多 255 个字符");
        }
        String targetStatus = approved ? AuditStatus.APPROVED.name() : AuditStatus.REJECTED.name();
        LocalDateTime now = TimeUtil.now();
        merchantMapper.update(null, new LambdaUpdateWrapper<Merchant>()
                .eq(Merchant::getId, merchant.getId())
                .eq(Merchant::getStatus, AuditStatus.PENDING.name())
                .set(Merchant::getStatus, targetStatus)
                .set(Merchant::getAuditRemark, remark == null || remark.isEmpty() ? null : remark)
                .set(Merchant::getAuditedBy, admin.getUserId())
                .set(Merchant::getAuditedAt, now));
        if (approved) {
            sysUserMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                    .eq(SysUser::getId, merchant.getOwnerUserId())
                    .set(SysUser::getRole, Role.MERCHANT.name()));
        }
        cacheService.evictDashboard();
        return buildMerchantVOs(List.of(merchantMapper.selectById(id))).get(0);
    }

    /**
     * 商家查看本人资料（D-06；PENDING/REJECTED 商家也可查看）。
     *
     * @return 商家 VO
     */
    public MerchantVO getProfile() {
        UserPrincipal principal = UserContext.requireUser();
        Merchant merchant = merchantMapper.selectOne(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getOwnerUserId, principal.getUserId()).last("LIMIT 1"));
        if (merchant == null) {
            throw new BusinessException(ErrorCode.MERCHANT_NOT_FOUND);
        }
        return buildMerchantVOs(List.of(merchant)).get(0);
    }

    /**
     * 商家修改本人资料（D-07）：仅已通过审核商家可改；只更新非空字段，不改变审核状态。
     *
     * @param request 修改请求
     * @return 更新后的商家 VO
     */
    @Transactional
    public MerchantVO updateProfile(MerchantDtos.MerchantUpdateRequest request) {
        UserPrincipal principal = UserContext.requireUser();
        Merchant merchant = merchantMapper.selectOne(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getOwnerUserId, principal.getUserId()).last("LIMIT 1"));
        if (merchant == null) {
            throw new BusinessException(ErrorCode.MERCHANT_NOT_FOUND);
        }
        if (!AuditStatus.APPROVED.name().equals(merchant.getStatus())) {
            throw new BusinessException(ErrorCode.MERCHANT_NOT_APPROVED, "商家未通过审核，暂不可修改资料");
        }
        LambdaUpdateWrapper<Merchant> update = new LambdaUpdateWrapper<Merchant>()
                .eq(Merchant::getId, merchant.getId());
        boolean changed = false;
        if (request.getShopName() != null) {
            String shopName = requireText(request.getShopName(), "店铺名称", 80);
            long dup = merchantMapper.selectCount(new LambdaQueryWrapper<Merchant>()
                    .eq(Merchant::getShopName, shopName).ne(Merchant::getId, merchant.getId()));
            if (dup > 0) {
                throw new BusinessException(ErrorCode.MERCHANT_SHOP_NAME_EXISTS);
            }
            update.set(Merchant::getShopName, shopName);
            changed = true;
        }
        if (request.getContactName() != null) {
            update.set(Merchant::getContactName, requireText(request.getContactName(), "联系人", 50));
            changed = true;
        }
        if (request.getContactPhone() != null) {
            update.set(Merchant::getContactPhone, requirePhone(request.getContactPhone()));
            changed = true;
        }
        if (request.getDescription() != null) {
            update.set(Merchant::getDescription, optionalText(request.getDescription(), "店铺简介", 255));
            changed = true;
        }
        if (request.getAddressDetail() != null) {
            update.set(Merchant::getAddressDetail, requireText(request.getAddressDetail(), "取餐地址", 255));
            changed = true;
        }
        if (request.getPickupX() != null) {
            update.set(Merchant::getPickupX, coordinate(request.getPickupX(), "pickupX"));
            changed = true;
        }
        if (request.getPickupY() != null) {
            update.set(Merchant::getPickupY, coordinate(request.getPickupY(), "pickupY"));
            changed = true;
        }
        if (request.getBusinessHours() != null) {
            update.set(Merchant::getBusinessHours, optionalText(request.getBusinessHours(), "营业时间", 80));
            changed = true;
        }
        if (request.getLogoUrl() != null) {
            update.set(Merchant::getLogoUrl, optionalNullable(request.getLogoUrl(), "Logo 地址", 255));
            changed = true;
        }
        if (changed) {
            try {
                merchantMapper.update(null, update);
            } catch (DuplicateKeyException e) {
                throw new BusinessException(ErrorCode.MERCHANT_SHOP_NAME_EXISTS);
            }
        }
        return buildMerchantVOs(List.of(merchantMapper.selectById(merchant.getId()))).get(0);
    }

    /**
     * 批量组装商家 VO（评分、评价数、可售菜品数均为真实聚合）。
     *
     * @param merchants 商家实体列表
     * @return 商家 VO 列表（顺序与入参一致）
     */
    public List<MerchantVO> buildMerchantVOs(List<Merchant> merchants) {
        List<MerchantVO> result = new ArrayList<>();
        if (merchants == null || merchants.isEmpty()) {
            return result;
        }
        List<Long> ids = merchants.stream().map(Merchant::getId).toList();
        Map<Long, long[]> reviewAgg = new HashMap<>();
        List<Review> reviews = reviewMapper.selectList(new LambdaQueryWrapper<Review>().in(Review::getMerchantId, ids));
        for (Review review : reviews) {
            long[] agg = reviewAgg.computeIfAbsent(review.getMerchantId(), k -> new long[2]);
            agg[0] += 1;
            agg[1] += review.getRating() == null ? 0 : review.getRating();
        }
        Map<Long, Integer> dishCounts = new HashMap<>();
        List<Dish> sellableDishes = dishMapper.selectList(new LambdaQueryWrapper<Dish>()
                .in(Dish::getMerchantId, ids)
                .eq(Dish::getDeleted, 0)
                .eq(Dish::getAuditStatus, AuditStatus.APPROVED.name())
                .eq(Dish::getStatus, DishStatus.ON_SALE.name()));
        for (Dish dish : sellableDishes) {
            dishCounts.merge(dish.getMerchantId(), 1, Integer::sum);
        }
        for (Merchant merchant : merchants) {
            MerchantVO vo = new MerchantVO();
            vo.setId(merchant.getId());
            vo.setOwnerUserId(merchant.getOwnerUserId());
            vo.setShopName(merchant.getShopName());
            vo.setContactName(merchant.getContactName());
            vo.setContactPhone(merchant.getContactPhone());
            vo.setDescription(merchant.getDescription());
            vo.setAddressDetail(merchant.getAddressDetail());
            vo.setPickupX(NumUtil.round(merchant.getPickupX(), 2));
            vo.setPickupY(NumUtil.round(merchant.getPickupY(), 2));
            vo.setBusinessHours(merchant.getBusinessHours());
            vo.setLogoUrl(merchant.getLogoUrl());
            vo.setStatus(merchant.getStatus());
            vo.setStatusLabel(AuditStatus.labelOf(merchant.getStatus()));
            vo.setAuditRemark(merchant.getAuditRemark());
            vo.setAuditedAt(merchant.getAuditedAt());
            vo.setCreatedAt(merchant.getCreatedAt());
            vo.setUpdatedAt(merchant.getUpdatedAt());
            long[] agg = reviewAgg.getOrDefault(merchant.getId(), new long[2]);
            vo.setReviewCount((int) agg[0]);
            vo.setRating(agg[0] == 0 ? new BigDecimal("0.00")
                    : BigDecimal.valueOf(agg[1]).divide(BigDecimal.valueOf(agg[0]), 2, RoundingMode.HALF_UP));
            vo.setDishCount(dishCounts.getOrDefault(merchant.getId(), 0));
            result.add(vo);
        }
        return result;
    }

    /**
     * 校验必填文本，返回去空白结果。
     *
     * @param value 原值
     * @param label 字段名
     * @param max   最大长度
     * @return 校验后的文本
     */
    private String requireText(String value, String label, int max) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, label + "不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, label + "最多 " + max + " 个字符");
        }
        return trimmed;
    }

    /**
     * 校验可选文本（null → 空串；非空校验最大长度）。
     *
     * @param value 原值
     * @param label 字段名
     * @param max   最大长度
     * @return 校验后的文本
     */
    private String optionalText(String value, String label, int max) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, label + "最多 " + max + " 个字符");
        }
        return trimmed;
    }

    /**
     * 校验可选可空文本（空串存 null）。
     *
     * @param value 原值
     * @param label 字段名
     * @param max   最大长度
     * @return 校验后的文本或 null
     */
    private String optionalNullable(String value, String label, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, label + "最多 " + max + " 个字符");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 校验联系电话。
     *
     * @param phone 原值
     * @return 去空白后的手机号
     */
    private String requirePhone(String phone) {
        String value = phone == null ? "" : phone.trim();
        if (!PHONE_PATTERN.matcher(value).matches()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "联系电话须为 11 位大陆手机号");
        }
        return value;
    }

    /**
     * 校验坐标（0–1000，保留 2 位小数）。
     *
     * @param value 原值
     * @param label 字段名
     * @return 合法坐标
     */
    private BigDecimal coordinate(BigDecimal value, String label) {
        if (value == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, label + " 不能为空");
        }
        if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(new BigDecimal("1000")) > 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, label + " 须在 0–1000 之间");
        }
        return NumUtil.round(value, 2);
    }
}
