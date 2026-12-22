package com.winggo.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.winggo.common.BusinessException;
import com.winggo.common.ErrorCode;
import com.winggo.common.NumUtil;
import com.winggo.common.UserContext;
import com.winggo.common.UserPrincipal;
import com.winggo.dto.AddressDtos;
import com.winggo.entity.ConsumerAddress;
import com.winggo.mapper.ConsumerAddressMapper;
import com.winggo.vo.AddressVO;

import lombok.RequiredArgsConstructor;

/**
 * 消费者地址服务：仅本人可读写；最多 20 条；首个地址自动默认；设默认时同事务取消其余默认。
 */
@Service
@RequiredArgsConstructor
public class AddressService {

    /** 地址数量上限。 */
    public static final int MAX_ADDRESSES = 20;

    private static final Pattern PHONE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");

    private final ConsumerAddressMapper addressMapper;

    /**
     * 地址列表（默认地址优先，再按 id 倒序）。
     *
     * @return 当前用户地址列表
     */
    public List<AddressVO> list() {
        Long userId = UserContext.requireUser().getUserId();
        List<ConsumerAddress> list = addressMapper.selectList(new LambdaQueryWrapper<ConsumerAddress>()
                .eq(ConsumerAddress::getUserId, userId)
                .orderByDesc(ConsumerAddress::getIsDefault)
                .orderByDesc(ConsumerAddress::getId));
        return list.stream().map(AddressService::toVO).toList();
    }

    /**
     * 新增地址（首个自动默认；isDefault=true 时取消其余默认）。
     *
     * @param request 地址请求
     * @return 新地址 VO
     */
    @Transactional
    public AddressVO create(AddressDtos.AddressRequest request) {
        Long userId = UserContext.requireUser().getUserId();
        long count = addressMapper.selectCount(new LambdaQueryWrapper<ConsumerAddress>()
                .eq(ConsumerAddress::getUserId, userId));
        if (count >= MAX_ADDRESSES) {
            throw new BusinessException(ErrorCode.ADDRESS_LIMIT_REACHED);
        }

        ConsumerAddress entity = new ConsumerAddress();
        entity.setUserId(userId);
        entity.setReceiverName(validateRequiredText(request.getReceiverName(), "收货人", 50));
        entity.setPhone(validatePhone(request.getPhone()));
        entity.setAddressDetail(validateRequiredText(request.getAddressDetail(), "收货地址", 255));
        entity.setX(validateCoordinate(request.getX(), "x"));
        entity.setY(validateCoordinate(request.getY(), "y"));
        boolean makeDefault = Boolean.TRUE.equals(request.getIsDefault()) || count == 0;
        if (makeDefault) {
            clearDefault(userId, null);
        }
        entity.setIsDefault(makeDefault ? 1 : 0);
        addressMapper.insert(entity);
        return toVO(addressMapper.selectById(entity.getId()));
    }

    /**
     * 修改地址（部分字段缺省表示保持原值；isDefault=true 时取消其余默认）。
     *
     * @param id      地址 id
     * @param request 地址请求
     * @return 更新后的地址 VO
     */
    @Transactional
    public AddressVO update(Long id, AddressDtos.AddressRequest request) {
        Long userId = UserContext.requireUser().getUserId();
        ConsumerAddress existing = requireOwned(id, userId);

        LambdaUpdateWrapper<ConsumerAddress> update = new LambdaUpdateWrapper<ConsumerAddress>()
                .eq(ConsumerAddress::getId, existing.getId())
                .eq(ConsumerAddress::getUserId, userId);
        boolean changed = false;
        if (request.getReceiverName() != null) {
            update.set(ConsumerAddress::getReceiverName, validateRequiredText(request.getReceiverName(), "收货人", 50));
            changed = true;
        }
        if (request.getPhone() != null) {
            update.set(ConsumerAddress::getPhone, validatePhone(request.getPhone()));
            changed = true;
        }
        if (request.getAddressDetail() != null) {
            update.set(ConsumerAddress::getAddressDetail, validateRequiredText(request.getAddressDetail(), "收货地址", 255));
            changed = true;
        }
        if (request.getX() != null) {
            update.set(ConsumerAddress::getX, validateCoordinate(request.getX(), "x"));
            changed = true;
        }
        if (request.getY() != null) {
            update.set(ConsumerAddress::getY, validateCoordinate(request.getY(), "y"));
            changed = true;
        }
        if (request.getIsDefault() != null) {
            if (Boolean.TRUE.equals(request.getIsDefault())) {
                clearDefault(userId, existing.getId());
                update.set(ConsumerAddress::getIsDefault, 1);
            } else {
                update.set(ConsumerAddress::getIsDefault, 0);
            }
            changed = true;
        }
        if (changed) {
            addressMapper.update(null, update);
        }
        return toVO(addressMapper.selectById(existing.getId()));
    }

    /**
     * 删除地址；若删除的是默认地址，则自动把剩余第一条（按 id 升序）设为默认。
     *
     * @param id 地址 id
     */
    @Transactional
    public void delete(Long id) {
        Long userId = UserContext.requireUser().getUserId();
        ConsumerAddress existing = requireOwned(id, userId);
        addressMapper.deleteById(existing.getId());
        if (existing.getIsDefault() != null && existing.getIsDefault() == 1) {
            ConsumerAddress next = addressMapper.selectOne(new LambdaQueryWrapper<ConsumerAddress>()
                    .eq(ConsumerAddress::getUserId, userId)
                    .orderByAsc(ConsumerAddress::getId)
                    .last("LIMIT 1"));
            if (next != null) {
                addressMapper.update(null, new LambdaUpdateWrapper<ConsumerAddress>()
                        .eq(ConsumerAddress::getId, next.getId())
                        .set(ConsumerAddress::getIsDefault, 1));
            }
        }
    }

    /**
     * 设为默认地址（同事务取消其余默认）。
     *
     * @param id 地址 id
     * @return 更新后的地址 VO
     */
    @Transactional
    public AddressVO setDefault(Long id) {
        Long userId = UserContext.requireUser().getUserId();
        ConsumerAddress existing = requireOwned(id, userId);
        clearDefault(userId, existing.getId());
        addressMapper.update(null, new LambdaUpdateWrapper<ConsumerAddress>()
                .eq(ConsumerAddress::getId, existing.getId())
                .eq(ConsumerAddress::getUserId, userId)
                .set(ConsumerAddress::getIsDefault, 1));
        return toVO(addressMapper.selectById(existing.getId()));
    }

    /**
     * 读取并校验地址归属：不存在 41000，非本人 30001。
     *
     * @param id     地址 id
     * @param userId 当前用户 id
     * @return 地址实体
     */
    private ConsumerAddress requireOwned(Long id, Long userId) {
        ConsumerAddress existing = addressMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(ErrorCode.ADDRESS_NOT_FOUND);
        }
        if (!existing.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.DATA_FORBIDDEN, "无权操作他人的收货地址");
        }
        return existing;
    }

    /**
     * 取消某用户其余地址的默认标记。
     *
     * @param userId  用户 id
     * @param keepId  保留的地址 id（可空，表示全部取消）
     */
    private void clearDefault(Long userId, Long keepId) {
        LambdaUpdateWrapper<ConsumerAddress> update = new LambdaUpdateWrapper<ConsumerAddress>()
                .eq(ConsumerAddress::getUserId, userId)
                .eq(ConsumerAddress::getIsDefault, 1)
                .set(ConsumerAddress::getIsDefault, 0);
        if (keepId != null) {
            update.ne(ConsumerAddress::getId, keepId);
        }
        addressMapper.update(null, update);
    }

    /**
     * 校验必填文本。
     *
     * @param value 原值
     * @param label 字段中文名
     * @param max   最大长度
     * @return 去空白后的文本
     */
    private String validateRequiredText(String value, String label, int max) {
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
     * 校验手机号。
     *
     * @param phone 原值
     * @return 去空白后的手机号
     */
    private String validatePhone(String phone) {
        String value = phone == null ? "" : phone.trim();
        if (!PHONE_PATTERN.matcher(value).matches()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "收货电话须为 11 位大陆手机号");
        }
        return value;
    }

    /**
     * 校验归一化坐标（0–1000，HALF_UP 保留 2 位小数）。
     *
     * @param value 原值
     * @param label 坐标名
     * @return 合法坐标
     */
    private BigDecimal validateCoordinate(BigDecimal value, String label) {
        if (value == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "坐标 " + label + " 不能为空");
        }
        if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(new BigDecimal("1000")) > 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "坐标 " + label + " 须在 0–1000 之间");
        }
        return NumUtil.round(value, 2);
    }

    /**
     * 实体转 VO。
     *
     * @param entity 地址实体
     * @return 地址 VO
     */
    private static AddressVO toVO(ConsumerAddress entity) {
        AddressVO vo = new AddressVO();
        vo.setId(entity.getId());
        vo.setReceiverName(entity.getReceiverName());
        vo.setPhone(entity.getPhone());
        vo.setAddressDetail(entity.getAddressDetail());
        vo.setX(NumUtil.round(entity.getX(), 2));
        vo.setY(NumUtil.round(entity.getY(), 2));
        vo.setIsDefault(entity.getIsDefault());
        vo.setCreatedAt(entity.getCreatedAt());
        vo.setUpdatedAt(entity.getUpdatedAt());
        return vo;
    }
}
