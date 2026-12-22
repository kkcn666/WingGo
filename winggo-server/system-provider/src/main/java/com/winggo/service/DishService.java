package com.winggo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
import com.winggo.dto.DishDtos;
import com.winggo.dto.MerchantDtos;
import com.winggo.entity.Dish;
import com.winggo.entity.DishCategory;
import com.winggo.entity.Merchant;
import com.winggo.mapper.DishCategoryMapper;
import com.winggo.mapper.DishMapper;
import com.winggo.mapper.MerchantMapper;
import com.winggo.vo.CategoryVO;
import com.winggo.vo.DishVO;
import com.winggo.vo.MerchantVO;
import com.winggo.vo.PublicMenuVO;

import lombok.RequiredArgsConstructor;

/**
 * 菜品与分类服务：公开菜单、商家分类/菜品管理、管理员菜品审核。
 *
 * <p>口径：公开菜单只暴露 APPROVED 商家 + APPROVED + ON_SALE + 未删除菜品；
 * 菜品内容修改强制重置 PENDING + OFF_SALE；非 APPROVED 不可上架（40013）；
 * 编辑/删除他人菜品 → 30001，越权分类 → 40014。</p>
 */
@Service
@RequiredArgsConstructor
public class DishService {

    private final DishMapper dishMapper;
    private final DishCategoryMapper categoryMapper;
    private final MerchantMapper merchantMapper;
    private final MerchantService merchantService;
    private final CacheService cacheService;

    // ==================== 公开菜单 ====================

    /**
     * 公开菜单（C-03）：APPROVED 商家 + 可售分类/菜品。
     *
     * @param merchantId 商家 id
     * @return 公开菜单 VO
     */
    public PublicMenuVO publicMenu(Long merchantId) {
        Merchant merchant = merchantMapper.selectById(merchantId);
        if (merchant == null || !AuditStatus.APPROVED.name().equals(merchant.getStatus())) {
            throw new BusinessException(ErrorCode.MERCHANT_NOT_FOUND);
        }
        MerchantVO merchantVO = merchantService.getPublicMerchant(merchantId);
        List<DishCategory> categories = categoryMapper.selectList(new LambdaQueryWrapper<DishCategory>()
                .eq(DishCategory::getMerchantId, merchantId)
                .orderByAsc(DishCategory::getSortOrder)
                .orderByAsc(DishCategory::getId));
        Map<Long, Integer> catSort = new HashMap<>();
        for (DishCategory category : categories) {
            catSort.put(category.getId(), category.getSortOrder() == null ? 0 : category.getSortOrder());
        }
        List<Dish> sellable = dishMapper.selectList(new LambdaQueryWrapper<Dish>()
                .eq(Dish::getMerchantId, merchantId)
                .eq(Dish::getDeleted, 0)
                .eq(Dish::getAuditStatus, AuditStatus.APPROVED.name())
                .eq(Dish::getStatus, DishStatus.ON_SALE.name()));
        sellable.sort(Comparator.comparing((Dish d) -> catSort.getOrDefault(d.getCategoryId(), Integer.MAX_VALUE))
                .thenComparing(Dish::getId));
        Map<Long, Integer> sellableByCategory = new HashMap<>();
        for (Dish dish : sellable) {
            sellableByCategory.merge(dish.getCategoryId(), 1, Integer::sum);
        }
        PublicMenuVO vo = new PublicMenuVO();
        vo.setMerchant(merchantVO);
        vo.setCategories(categories.stream().map(c -> toCategoryVO(c, sellableByCategory.getOrDefault(c.getId(), 0))).toList());
        vo.setDishes(buildDishVOs(sellable));
        return vo;
    }

    /**
     * 公开菜品详情（C-04）：仅可售菜品，否则统一 404/40008。
     *
     * @param dishId 菜品 id
     * @return 菜品 VO
     */
    public DishVO publicDish(Long dishId) {
        Dish dish = dishMapper.selectById(dishId);
        if (dish == null || dish.getDeleted() == null || dish.getDeleted() != 0
                || !AuditStatus.APPROVED.name().equals(dish.getAuditStatus())
                || !DishStatus.ON_SALE.name().equals(dish.getStatus())) {
            throw new BusinessException(ErrorCode.DISH_NOT_FOUND);
        }
        Merchant merchant = merchantMapper.selectById(dish.getMerchantId());
        if (merchant == null || !AuditStatus.APPROVED.name().equals(merchant.getStatus())) {
            throw new BusinessException(ErrorCode.DISH_NOT_FOUND);
        }
        return buildDishVOs(List.of(dish)).get(0);
    }

    // ==================== 商家分类 ====================

    /**
     * 商家分类列表（D-08，含未删除菜品数）。
     *
     * @return 分类列表
     */
    public List<CategoryVO> listCategories() {
        Merchant merchant = requireApprovedMerchant();
        List<DishCategory> categories = categoryMapper.selectList(new LambdaQueryWrapper<DishCategory>()
                .eq(DishCategory::getMerchantId, merchant.getId())
                .orderByAsc(DishCategory::getSortOrder)
                .orderByAsc(DishCategory::getId));
        Map<Long, Integer> counts = new HashMap<>();
        for (Dish dish : dishMapper.selectList(new LambdaQueryWrapper<Dish>()
                .eq(Dish::getMerchantId, merchant.getId()).eq(Dish::getDeleted, 0))) {
            counts.merge(dish.getCategoryId(), 1, Integer::sum);
        }
        List<CategoryVO> result = new ArrayList<>();
        for (DishCategory category : categories) {
            result.add(toCategoryVO(category, counts.getOrDefault(category.getId(), 0)));
        }
        return result;
    }

    /**
     * 新增分类（D-09）。
     *
     * @param request 分类请求
     * @return 分类 VO
     */
    @Transactional
    public CategoryVO createCategory(DishDtos.CategoryRequest request) {
        Merchant merchant = requireApprovedMerchant();
        String name = requireText(request.getName(), "分类名称", 30);
        int sortOrder = request.getSortOrder() == null ? 0 : request.getSortOrder();
        if (categoryMapper.selectCount(new LambdaQueryWrapper<DishCategory>()
                .eq(DishCategory::getMerchantId, merchant.getId()).eq(DishCategory::getName, name)) > 0) {
            throw new BusinessException(ErrorCode.CATEGORY_NAME_EXISTS);
        }
        DishCategory category = new DishCategory();
        category.setMerchantId(merchant.getId());
        category.setName(name);
        category.setSortOrder(sortOrder);
        try {
            categoryMapper.insert(category);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.CATEGORY_NAME_EXISTS);
        }
        return toCategoryVO(categoryMapper.selectById(category.getId()), 0);
    }

    /**
     * 修改分类（D-10，部分字段可缺省）。
     *
     * @param id      分类 id
     * @param request 分类请求
     * @return 分类 VO
     */
    @Transactional
    public CategoryVO updateCategory(Long id, DishDtos.CategoryRequest request) {
        Merchant merchant = requireApprovedMerchant();
        DishCategory category = requireOwnedCategory(id, merchant.getId());
        LambdaUpdateWrapper<DishCategory> update = new LambdaUpdateWrapper<DishCategory>()
                .eq(DishCategory::getId, category.getId());
        boolean changed = false;
        if (request.getName() != null) {
            String name = requireText(request.getName(), "分类名称", 30);
            long dup = categoryMapper.selectCount(new LambdaQueryWrapper<DishCategory>()
                    .eq(DishCategory::getMerchantId, merchant.getId())
                    .eq(DishCategory::getName, name)
                    .ne(DishCategory::getId, category.getId()));
            if (dup > 0) {
                throw new BusinessException(ErrorCode.CATEGORY_NAME_EXISTS);
            }
            update.set(DishCategory::getName, name);
            changed = true;
        }
        if (request.getSortOrder() != null) {
            update.set(DishCategory::getSortOrder, request.getSortOrder());
            changed = true;
        }
        if (changed) {
            try {
                categoryMapper.update(null, update);
            } catch (DuplicateKeyException e) {
                throw new BusinessException(ErrorCode.CATEGORY_NAME_EXISTS);
            }
        }
        long count = dishMapper.selectCount(new LambdaQueryWrapper<Dish>()
                .eq(Dish::getCategoryId, category.getId()).eq(Dish::getDeleted, 0));
        return toCategoryVO(categoryMapper.selectById(category.getId()), (int) count);
    }

    /**
     * 删除分类（D-11）：存在未删除菜品 → 40007。
     *
     * <p>边界：若仅剩软删除菜品（仍被外键引用），将其迁移到同店另一分类后再删除；
     * 若同店无其他分类可用，则同样返回 40007，避免破坏历史数据引用。</p>
     *
     * @param id 分类 id
     */
    @Transactional
    public void deleteCategory(Long id) {
        Merchant merchant = requireApprovedMerchant();
        DishCategory category = requireOwnedCategory(id, merchant.getId());
        long active = dishMapper.selectCount(new LambdaQueryWrapper<Dish>()
                .eq(Dish::getCategoryId, category.getId()).eq(Dish::getDeleted, 0));
        if (active > 0) {
            throw new BusinessException(ErrorCode.CATEGORY_HAS_DISHES);
        }
        long deletedDishes = dishMapper.selectCount(new LambdaQueryWrapper<Dish>()
                .eq(Dish::getCategoryId, category.getId()));
        if (deletedDishes > 0) {
            DishCategory alt = categoryMapper.selectOne(new LambdaQueryWrapper<DishCategory>()
                    .eq(DishCategory::getMerchantId, merchant.getId())
                    .ne(DishCategory::getId, category.getId())
                    .orderByAsc(DishCategory::getId).last("LIMIT 1"));
            if (alt == null) {
                throw new BusinessException(ErrorCode.CATEGORY_HAS_DISHES,
                        "分类下存在历史已删除菜品且无其他分类可迁移，暂不可删除");
            }
            dishMapper.update(null, new LambdaUpdateWrapper<Dish>()
                    .eq(Dish::getCategoryId, category.getId())
                    .set(Dish::getCategoryId, alt.getId()));
        }
        categoryMapper.deleteById(category.getId());
    }

    // ==================== 商家菜品 ====================

    /**
     * 商家菜品分页列表（D-12，仅本店、未删除）。
     *
     * @param page        页码
     * @param size        每页条数
     * @param keyword     名称关键字
     * @param categoryId  分类 id
     * @param status      上下架状态
     * @param auditStatus 审核状态
     * @return 分页菜品
     */
    public PageResult<DishVO> merchantDishes(Integer page, Integer size, String keyword, Long categoryId,
                                             String status, String auditStatus) {
        PageUtils.PageParam p = PageUtils.normalize(page, size);
        Merchant merchant = requireApprovedMerchant();
        LambdaQueryWrapper<Dish> wrapper = new LambdaQueryWrapper<Dish>()
                .eq(Dish::getMerchantId, merchant.getId()).eq(Dish::getDeleted, 0);
        if (categoryId != null) {
            DishCategory category = categoryMapper.selectById(categoryId);
            if (category == null) {
                throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND);
            }
            if (!category.getMerchantId().equals(merchant.getId())) {
                throw new BusinessException(ErrorCode.CATEGORY_NOT_BELONG_TO_MERCHANT);
            }
            wrapper.eq(Dish::getCategoryId, categoryId);
        }
        if (status != null && !status.isBlank()) {
            if (!DishStatus.isValid(status.trim())) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "status 非法，仅支持 ON_SALE/OFF_SALE");
            }
            wrapper.eq(Dish::getStatus, status.trim());
        }
        if (auditStatus != null && !auditStatus.isBlank()) {
            if (!AuditStatus.isValid(auditStatus.trim())) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "auditStatus 非法，仅支持 PENDING/APPROVED/REJECTED");
            }
            wrapper.eq(Dish::getAuditStatus, auditStatus.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(Dish::getName, keyword.trim());
        }
        wrapper.orderByDesc(Dish::getId);
        Page<Dish> result = dishMapper.selectPage(new Page<>(p.page(), p.size()), wrapper);
        return PageResult.of(buildDishVOs(result.getRecords()), result.getTotal(), p.page(), p.size());
    }

    /**
     * 商家查看本人菜品详情（D-13）。
     *
     * @param id 菜品 id
     * @return 菜品 VO
     */
    public DishVO merchantDish(Long id) {
        Merchant merchant = requireApprovedMerchant();
        Dish dish = requireOwnedDish(id, merchant.getId());
        return buildDishVOs(List.of(dish)).get(0);
    }

    /**
     * 新增菜品（D-14）：强制 auditStatus=PENDING；status 缺省 OFF_SALE，显式传入则保留。
     *
     * @param request 菜品请求
     * @return 菜品 VO
     */
    @Transactional
    public DishVO createDish(DishDtos.DishRequest request) {
        Merchant merchant = requireApprovedMerchant();
        String name = requireText(request.getName(), "菜品名称", 60);
        DishCategory category = requireOwnedCategory(request.getCategoryId(), merchant.getId());
        BigDecimal price = validatePrice(request.getPrice());
        int weight = validateWeight(request.getWeightGrams());
        String description = optionalText(request.getDescription(), "菜品描述", 255);
        String imageUrl = optionalNullable(request.getImageUrl(), "图片地址", 255);
        String status = DishStatus.OFF_SALE.name();
        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            String requested = request.getStatus().trim();
            if (!DishStatus.isValid(requested)) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "status 非法，仅支持 ON_SALE/OFF_SALE");
            }
            status = requested;
        }
        Dish dish = new Dish();
        dish.setMerchantId(merchant.getId());
        dish.setCategoryId(category.getId());
        dish.setName(name);
        dish.setDescription(description);
        dish.setPrice(price);
        dish.setWeightGrams(weight);
        dish.setImageUrl(imageUrl);
        dish.setStatus(status);
        dish.setAuditStatus(AuditStatus.PENDING.name());
        dish.setAuditRemark(null);
        dish.setSalesCount(0);
        dish.setDeleted(0);
        dishMapper.insert(dish);
        return buildDishVOs(List.of(dishMapper.selectById(dish.getId()))).get(0);
    }

    /**
     * 修改菜品（D-15）：内容更新后强制 auditStatus=PENDING、status=OFF_SALE、清空 auditRemark。
     *
     * @param id      菜品 id
     * @param request 菜品请求
     * @return 菜品 VO
     */
    @Transactional
    public DishVO updateDish(Long id, DishDtos.DishRequest request) {
        Merchant merchant = requireApprovedMerchant();
        Dish dish = requireOwnedDish(id, merchant.getId());
        LambdaUpdateWrapper<Dish> update = new LambdaUpdateWrapper<Dish>()
                .eq(Dish::getId, dish.getId())
                .eq(Dish::getMerchantId, merchant.getId())
                .eq(Dish::getDeleted, 0);
        if (request.getName() != null) {
            update.set(Dish::getName, requireText(request.getName(), "菜品名称", 60));
        }
        if (request.getCategoryId() != null) {
            DishCategory category = requireOwnedCategory(request.getCategoryId(), merchant.getId());
            update.set(Dish::getCategoryId, category.getId());
        }
        if (request.getDescription() != null) {
            update.set(Dish::getDescription, optionalText(request.getDescription(), "菜品描述", 255));
        }
        if (request.getPrice() != null) {
            update.set(Dish::getPrice, validatePrice(request.getPrice()));
        }
        if (request.getWeightGrams() != null) {
            update.set(Dish::getWeightGrams, validateWeight(request.getWeightGrams()));
        }
        if (request.getImageUrl() != null) {
            update.set(Dish::getImageUrl, optionalNullable(request.getImageUrl(), "图片地址", 255));
        }
        // 无论修改了哪个字段，均视为内容更新：强制重新审核 + 下架
        update.set(Dish::getAuditStatus, AuditStatus.PENDING.name())
                .set(Dish::getStatus, DishStatus.OFF_SALE.name())
                .set(Dish::getAuditRemark, null);
        dishMapper.update(null, update);
        return buildDishVOs(List.of(dishMapper.selectById(dish.getId()))).get(0);
    }

    /**
     * 商家上下架（D-16）：未通过审核的菜品不可上架（40013）。
     *
     * @param id      菜品 id
     * @param request 上下架请求
     * @return 菜品 VO
     */
    @Transactional
    public DishVO updateDishStatus(Long id, DishDtos.DishStatusRequest request) {
        Merchant merchant = requireApprovedMerchant();
        Dish dish = requireOwnedDish(id, merchant.getId());
        String target = request.getStatus() == null ? "" : request.getStatus().trim();
        if (!DishStatus.isValid(target)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "status 非法，仅支持 ON_SALE/OFF_SALE");
        }
        if (DishStatus.ON_SALE.name().equals(target)
                && !AuditStatus.APPROVED.name().equals(dish.getAuditStatus())) {
            throw new BusinessException(ErrorCode.DISH_NOT_APPROVED);
        }
        dishMapper.update(null, new LambdaUpdateWrapper<Dish>()
                .eq(Dish::getId, dish.getId())
                .eq(Dish::getMerchantId, merchant.getId())
                .eq(Dish::getDeleted, 0)
                .set(Dish::getStatus, target));
        return buildDishVOs(List.of(dishMapper.selectById(dish.getId()))).get(0);
    }

    /**
     * 软删除菜品（D-17）：deleted=1，历史订单快照不受影响。
     *
     * @param id 菜品 id
     */
    @Transactional
    public void deleteDish(Long id) {
        Merchant merchant = requireApprovedMerchant();
        Dish dish = requireOwnedDish(id, merchant.getId());
        dishMapper.update(null, new LambdaUpdateWrapper<Dish>()
                .eq(Dish::getId, dish.getId())
                .eq(Dish::getMerchantId, merchant.getId())
                .set(Dish::getDeleted, 1));
    }

    // ==================== 管理员菜品 ====================

    /**
     * 管理员菜品分页列表（D-18，未删除）。
     *
     * @param page        页码
     * @param size        每页条数
     * @param merchantId  商家 id（可选）
     * @param auditStatus 审核状态（可选）
     * @param status      上下架状态（可选）
     * @param keyword     名称关键字（可选）
     * @return 分页菜品
     */
    public PageResult<DishVO> adminDishes(Integer page, Integer size, Long merchantId, String auditStatus,
                                          String status, String keyword) {
        PageUtils.PageParam p = PageUtils.normalize(page, size);
        LambdaQueryWrapper<Dish> wrapper = new LambdaQueryWrapper<Dish>().eq(Dish::getDeleted, 0);
        if (merchantId != null) {
            wrapper.eq(Dish::getMerchantId, merchantId);
        }
        if (auditStatus != null && !auditStatus.isBlank()) {
            if (!AuditStatus.isValid(auditStatus.trim())) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "auditStatus 非法，仅支持 PENDING/APPROVED/REJECTED");
            }
            wrapper.eq(Dish::getAuditStatus, auditStatus.trim());
        }
        if (status != null && !status.isBlank()) {
            if (!DishStatus.isValid(status.trim())) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "status 非法，仅支持 ON_SALE/OFF_SALE");
            }
            wrapper.eq(Dish::getStatus, status.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(Dish::getName, keyword.trim());
        }
        wrapper.orderByDesc(Dish::getId);
        Page<Dish> result = dishMapper.selectPage(new Page<>(p.page(), p.size()), wrapper);
        return PageResult.of(buildDishVOs(result.getRecords()), result.getTotal(), p.page(), p.size());
    }

    /**
     * 管理员查看菜品详情（D-19）。
     *
     * @param id 菜品 id
     * @return 菜品 VO
     */
    public DishVO adminDish(Long id) {
        Dish dish = dishMapper.selectById(id);
        if (dish == null || dish.getDeleted() == null || dish.getDeleted() != 0) {
            throw new BusinessException(ErrorCode.DISH_NOT_FOUND);
        }
        return buildDishVOs(List.of(dish)).get(0);
    }

    /**
     * 管理员审核菜品（D-20）：仅 PENDING 可审；驳回必填原因并置 REJECTED + OFF_SALE；通过置 APPROVED。
     *
     * @param id      菜品 id
     * @param request 审核请求
     * @return 菜品 VO
     */
    @Transactional
    public DishVO auditDish(Long id, MerchantDtos.AuditRequest request) {
        Dish dish = dishMapper.selectById(id);
        if (dish == null || dish.getDeleted() == null || dish.getDeleted() != 0) {
            throw new BusinessException(ErrorCode.DISH_NOT_FOUND);
        }
        if (!AuditStatus.PENDING.name().equals(dish.getAuditStatus())) {
            throw new BusinessException(ErrorCode.DISH_AUDIT_STATUS_INVALID);
        }
        boolean approved = Boolean.TRUE.equals(request.getApproved());
        String remark = request.getRemark() == null ? null : request.getRemark().trim();
        if (!approved && (remark == null || remark.isEmpty())) {
            throw new BusinessException(ErrorCode.DISH_REJECT_REMARK_REQUIRED);
        }
        if (remark != null && remark.length() > 255) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "审核意见最多 255 个字符");
        }
        LambdaUpdateWrapper<Dish> update = new LambdaUpdateWrapper<Dish>()
                .eq(Dish::getId, dish.getId())
                .eq(Dish::getAuditStatus, AuditStatus.PENDING.name())
                .eq(Dish::getDeleted, 0);
        if (approved) {
            update.set(Dish::getAuditStatus, AuditStatus.APPROVED.name())
                    .set(Dish::getAuditRemark, remark == null || remark.isEmpty() ? null : remark);
        } else {
            update.set(Dish::getAuditStatus, AuditStatus.REJECTED.name())
                    .set(Dish::getStatus, DishStatus.OFF_SALE.name())
                    .set(Dish::getAuditRemark, remark);
        }
        dishMapper.update(null, update);
        cacheService.evictDashboard();
        return buildDishVOs(List.of(dishMapper.selectById(dish.getId()))).get(0);
    }

    // ==================== 内部辅助 ====================

    /**
     * 校验当前登录商家已通过审核并返回商家实体。
     *
     * @return 商家实体
     */
    private Merchant requireApprovedMerchant() {
        UserPrincipal principal = UserContext.requireUser();
        Merchant merchant = merchantMapper.selectOne(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getOwnerUserId, principal.getUserId()).last("LIMIT 1"));
        if (merchant == null || !AuditStatus.APPROVED.name().equals(merchant.getStatus())) {
            throw new BusinessException(ErrorCode.MERCHANT_NOT_APPROVED);
        }
        return merchant;
    }

    /**
     * 读取并校验分类归属：不存在 40005，非本店 40014。
     *
     * @param categoryId 分类 id
     * @param merchantId 商家 id
     * @return 分类实体
     */
    private DishCategory requireOwnedCategory(Long categoryId, Long merchantId) {
        if (categoryId == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "categoryId 不能为空");
        }
        DishCategory category = categoryMapper.selectById(categoryId);
        if (category == null) {
            throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND);
        }
        if (!category.getMerchantId().equals(merchantId)) {
            throw new BusinessException(ErrorCode.CATEGORY_NOT_BELONG_TO_MERCHANT);
        }
        return category;
    }

    /**
     * 读取并校验菜品归属：不存在/已删除 40008，非本店 30001。
     *
     * @param id         菜品 id
     * @param merchantId 商家 id
     * @return 菜品实体
     */
    private Dish requireOwnedDish(Long id, Long merchantId) {
        Dish dish = dishMapper.selectById(id);
        if (dish == null || dish.getDeleted() == null || dish.getDeleted() != 0) {
            throw new BusinessException(ErrorCode.DISH_NOT_FOUND);
        }
        if (!dish.getMerchantId().equals(merchantId)) {
            throw new BusinessException(ErrorCode.DATA_FORBIDDEN, "无权操作其他商家的菜品");
        }
        return dish;
    }

    /**
     * 批量组装菜品 VO（含商家名、分类名与中文标签）。
     *
     * @param dishes 菜品实体列表
     * @return 菜品 VO 列表
     */
    public List<DishVO> buildDishVOs(List<Dish> dishes) {
        List<DishVO> result = new ArrayList<>();
        if (dishes == null || dishes.isEmpty()) {
            return result;
        }
        Set<Long> merchantIds = new HashSet<>();
        Set<Long> categoryIds = new HashSet<>();
        for (Dish dish : dishes) {
            merchantIds.add(dish.getMerchantId());
            categoryIds.add(dish.getCategoryId());
        }
        Map<Long, Merchant> merchantMap = new HashMap<>();
        for (Merchant merchant : merchantMapper.selectBatchIds(merchantIds)) {
            merchantMap.put(merchant.getId(), merchant);
        }
        Map<Long, DishCategory> categoryMap = new HashMap<>();
        for (DishCategory category : categoryMapper.selectBatchIds(categoryIds)) {
            categoryMap.put(category.getId(), category);
        }
        for (Dish dish : dishes) {
            DishVO vo = new DishVO();
            vo.setId(dish.getId());
            vo.setMerchantId(dish.getMerchantId());
            Merchant merchant = merchantMap.get(dish.getMerchantId());
            vo.setMerchantName(merchant == null ? null : merchant.getShopName());
            vo.setCategoryId(dish.getCategoryId());
            DishCategory category = categoryMap.get(dish.getCategoryId());
            vo.setCategoryName(category == null ? null : category.getName());
            vo.setName(dish.getName());
            vo.setDescription(dish.getDescription() == null ? "" : dish.getDescription());
            vo.setPrice(NumUtil.money(dish.getPrice()));
            vo.setWeightGrams(dish.getWeightGrams());
            vo.setImageUrl(dish.getImageUrl());
            vo.setStatus(dish.getStatus());
            vo.setStatusLabel(DishStatus.labelOf(dish.getStatus()));
            vo.setAuditStatus(dish.getAuditStatus());
            vo.setAuditLabel(AuditStatus.labelOf(dish.getAuditStatus()));
            vo.setAuditRemark(dish.getAuditRemark());
            vo.setSalesCount(dish.getSalesCount() == null ? 0 : dish.getSalesCount());
            vo.setCreatedAt(dish.getCreatedAt());
            vo.setUpdatedAt(dish.getUpdatedAt());
            result.add(vo);
        }
        return result;
    }

    /**
     * 构造分类 VO。
     *
     * @param category  分类实体
     * @param dishCount 菜品数
     * @return 分类 VO
     */
    private CategoryVO toCategoryVO(DishCategory category, int dishCount) {
        CategoryVO vo = new CategoryVO();
        vo.setId(category.getId());
        vo.setMerchantId(category.getMerchantId());
        vo.setName(category.getName());
        vo.setSortOrder(category.getSortOrder());
        vo.setDishCount(dishCount);
        vo.setCreatedAt(category.getCreatedAt());
        return vo;
    }

    /**
     * 校验菜品名称等必填文本。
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
     * 校验可选文本（null → 空串）。
     *
     * @param value 原值
     * @param label 字段名
     * @param max   最大长度
     * @return 文本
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
     * 校验可选可空文本。
     *
     * @param value 原值
     * @param label 字段名
     * @param max   最大长度
     * @return 文本或 null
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
     * 校验菜品价格（>0，最多两位小数，DECIMAL(10,2) 范围）。
     *
     * @param price 原值
     * @return 校验后的价格（2 位小数）
     */
    private BigDecimal validatePrice(BigDecimal price) {
        if (price == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "菜品价格不能为空");
        }
        if (price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "菜品价格必须大于 0");
        }
        if (price.stripTrailingZeros().scale() > 2) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "菜品价格最多保留两位小数");
        }
        if (price.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "菜品价格超出范围");
        }
        return price.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 校验菜品重量（1–10000g）。
     *
     * @param weight 原值
     * @return 合法重量
     */
    private int validateWeight(Integer weight) {
        if (weight == null || weight < 1 || weight > 10000) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "菜品重量须为 1–10000g");
        }
        return weight;
    }
}
