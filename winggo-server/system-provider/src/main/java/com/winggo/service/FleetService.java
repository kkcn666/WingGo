package com.winggo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.DataIntegrityViolationException;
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
import com.winggo.common.enums.DroneStatus;
import com.winggo.common.enums.NestStatus;
import com.winggo.common.enums.TaskStatus;
import com.winggo.dto.FleetDtos;
import com.winggo.entity.DeliveryTask;
import com.winggo.entity.Drone;
import com.winggo.entity.DroneNest;
import com.winggo.entity.OrderEntity;
import com.winggo.mapper.DeliveryTaskMapper;
import com.winggo.mapper.DroneMapper;
import com.winggo.mapper.DroneNestMapper;
import com.winggo.mapper.OrderMapper;
import com.winggo.vo.DroneVO;
import com.winggo.vo.NestVO;

import lombok.RequiredArgsConstructor;

/**
 * 机队与机巢服务（FR-06）：机巢与无人机档案 CRUD、启停、容量校验与运行态保护。
 *
 * <p>运行态字段（status/battery/currentLoad/currentTask）只由派单与集中状态机修改；
 * 普通档案编辑接口永不触碰。任何机队/机巢变更后失效看板与无人机实时投影缓存。</p>
 */
@Service
@RequiredArgsConstructor
public class FleetService {

    private final DroneNestMapper nestMapper;
    private final DroneMapper droneMapper;
    private final DeliveryTaskMapper taskMapper;
    private final OrderMapper orderMapper;
    private final CacheService cacheService;

    // ==================== 机巢 H-01 ~ H-06 ====================

    /**
     * 机巢分页列表（H-01，含无人机数量与可用数量）。
     *
     * @param page    页码
     * @param size    每页条数
     * @param keyword 编号/名称/位置关键字
     * @param status  状态筛选
     * @return 分页机巢
     */
    public PageResult<NestVO> listNests(Integer page, Integer size, String keyword, String status) {
        PageUtils.PageParam p = PageUtils.normalize(page, size);
        LambdaQueryWrapper<DroneNest> wrapper = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            if (!NestStatus.isValid(status.trim())) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "status 非法，仅支持 ENABLED/DISABLED");
            }
            wrapper.eq(DroneNest::getStatus, status.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            wrapper.and(w -> w.like(DroneNest::getCode, k).or().like(DroneNest::getName, k)
                    .or().like(DroneNest::getLocationName, k));
        }
        wrapper.orderByAsc(DroneNest::getId);
        Page<DroneNest> result = nestMapper.selectPage(new Page<>(p.page(), p.size()), wrapper);
        return PageResult.of(buildNestVOs(result.getRecords()), result.getTotal(), p.page(), p.size());
    }

    /**
     * 机巢详情（H-02）。
     *
     * @param id 机巢 id
     * @return 机巢 VO
     */
    public NestVO getNest(Long id) {
        DroneNest nest = nestMapper.selectById(id);
        if (nest == null) {
            throw new BusinessException(ErrorCode.NEST_NOT_FOUND);
        }
        return buildNestVOs(List.of(nest)).get(0);
    }

    /**
     * 新增机巢（H-03）。
     *
     * @param request 机巢请求
     * @return 机巢 VO
     */
    @Transactional
    public NestVO createNest(FleetDtos.NestRequest request) {
        String code = requireText(request.getCode(), "机巢编号", 30);
        String name = requireText(request.getName(), "机巢名称", 50);
        String locationName = requireText(request.getLocationName(), "位置名称", 100);
        BigDecimal x = coordinate(request.getX(), "x");
        BigDecimal y = coordinate(request.getY(), "y");
        int capacity = validateCapacity(request.getCapacity());
        String status = NestStatus.ENABLED.name();
        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            status = validateNestStatus(request.getStatus());
        }
        String remark = optionalText(request.getRemark(), "备注", 255);
        if (nestMapper.selectCount(new LambdaQueryWrapper<DroneNest>().eq(DroneNest::getCode, code)) > 0) {
            throw new BusinessException(ErrorCode.NEST_CODE_EXISTS);
        }
        if (nestMapper.selectCount(new LambdaQueryWrapper<DroneNest>().eq(DroneNest::getName, name)) > 0) {
            throw new BusinessException(ErrorCode.NEST_NAME_EXISTS);
        }
        DroneNest nest = new DroneNest();
        nest.setCode(code);
        nest.setName(name);
        nest.setLocationName(locationName);
        nest.setX(x);
        nest.setY(y);
        nest.setCapacity(capacity);
        nest.setStatus(status);
        nest.setRemark(remark);
        try {
            nestMapper.insert(nest);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.NEST_CODE_EXISTS, "机巢编号或名称已存在");
        }
        cacheService.evictDashboard();
        return buildNestVOs(List.of(nestMapper.selectById(nest.getId()))).get(0);
    }

    /**
     * 修改机巢（H-04，部分字段可缺省；code/name 需保持唯一）。
     *
     * @param id      机巢 id
     * @param request 机巢请求
     * @return 机巢 VO
     */
    @Transactional
    public NestVO updateNest(Long id, FleetDtos.NestRequest request) {
        DroneNest nest = nestMapper.selectById(id);
        if (nest == null) {
            throw new BusinessException(ErrorCode.NEST_NOT_FOUND);
        }
        LambdaUpdateWrapper<DroneNest> update = new LambdaUpdateWrapper<DroneNest>().eq(DroneNest::getId, id);
        boolean changed = false;
        if (request.getCode() != null) {
            String code = requireText(request.getCode(), "机巢编号", 30);
            if (!code.equals(nest.getCode()) && nestMapper.selectCount(new LambdaQueryWrapper<DroneNest>()
                    .eq(DroneNest::getCode, code).ne(DroneNest::getId, id)) > 0) {
                throw new BusinessException(ErrorCode.NEST_CODE_EXISTS);
            }
            update.set(DroneNest::getCode, code);
            changed = true;
        }
        if (request.getName() != null) {
            String name = requireText(request.getName(), "机巢名称", 50);
            if (!name.equals(nest.getName()) && nestMapper.selectCount(new LambdaQueryWrapper<DroneNest>()
                    .eq(DroneNest::getName, name).ne(DroneNest::getId, id)) > 0) {
                throw new BusinessException(ErrorCode.NEST_NAME_EXISTS);
            }
            update.set(DroneNest::getName, name);
            changed = true;
        }
        if (request.getLocationName() != null) {
            update.set(DroneNest::getLocationName, requireText(request.getLocationName(), "位置名称", 100));
            changed = true;
        }
        if (request.getX() != null) {
            update.set(DroneNest::getX, coordinate(request.getX(), "x"));
            changed = true;
        }
        if (request.getY() != null) {
            update.set(DroneNest::getY, coordinate(request.getY(), "y"));
            changed = true;
        }
        if (request.getCapacity() != null) {
            int capacity = validateCapacity(request.getCapacity());
            long droneCount = droneMapper.selectCount(new LambdaQueryWrapper<Drone>().eq(Drone::getNestId, id));
            if (capacity < droneCount) {
                throw new BusinessException(ErrorCode.NEST_CAPACITY_TOO_SMALL,
                        "机巢容量不能小于当前无人机数量（" + droneCount + " 架）");
            }
            update.set(DroneNest::getCapacity, capacity);
            changed = true;
        }
        if (request.getStatus() != null) {
            update.set(DroneNest::getStatus, validateNestStatus(request.getStatus()));
            changed = true;
        }
        if (request.getRemark() != null) {
            update.set(DroneNest::getRemark, optionalNullable(request.getRemark(), "备注", 255));
            changed = true;
        }
        if (changed) {
            try {
                nestMapper.update(null, update);
            } catch (DuplicateKeyException e) {
                throw new BusinessException(ErrorCode.NEST_CODE_EXISTS, "机巢编号或名称已存在");
            }
        }
        evictFleetCaches(null);
        return buildNestVOs(List.of(nestMapper.selectById(id))).get(0);
    }

    /**
     * 机巢启停（H-05）。
     *
     * @param id      机巢 id
     * @param request 状态请求
     * @return 机巢 VO
     */
    @Transactional
    public NestVO updateNestStatus(Long id, FleetDtos.NestStatusRequest request) {
        DroneNest nest = nestMapper.selectById(id);
        if (nest == null) {
            throw new BusinessException(ErrorCode.NEST_NOT_FOUND);
        }
        String status = validateNestStatus(request.getStatus());
        nestMapper.update(null, new LambdaUpdateWrapper<DroneNest>()
                .eq(DroneNest::getId, id).set(DroneNest::getStatus, status));
        evictFleetCaches(null);
        return buildNestVOs(List.of(nestMapper.selectById(id))).get(0);
    }

    /**
     * 删除机巢（H-06）：仍有无人机或配送任务引用 → 70003。
     *
     * @param id 机巢 id
     */
    @Transactional
    public void deleteNest(Long id) {
        DroneNest nest = nestMapper.selectById(id);
        if (nest == null) {
            throw new BusinessException(ErrorCode.NEST_NOT_FOUND);
        }
        long drones = droneMapper.selectCount(new LambdaQueryWrapper<Drone>().eq(Drone::getNestId, id));
        long tasks = taskMapper.selectCount(new LambdaQueryWrapper<DeliveryTask>().eq(DeliveryTask::getNestId, id));
        if (drones > 0 || tasks > 0) {
            throw new BusinessException(ErrorCode.NEST_IN_USE);
        }
        try {
            nestMapper.deleteById(id);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.NEST_IN_USE);
        }
        evictFleetCaches(null);
    }

    // ==================== 无人机 H-07 ~ H-11 ====================

    /**
     * 无人机分页列表（H-07）。
     *
     * @param page    页码
     * @param size    每页条数
     * @param status  状态筛选
     * @param nestId  机巢筛选
     * @param keyword 编号/型号关键字
     * @return 分页无人机
     */
    public PageResult<DroneVO> listDrones(Integer page, Integer size, String status, Long nestId, String keyword) {
        PageUtils.PageParam p = PageUtils.normalize(page, size);
        LambdaQueryWrapper<Drone> wrapper = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            if (!DroneStatus.isValid(status.trim())) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                        "status 非法，仅支持 STANDBY/LOADING/DELIVERING/LANDING/RETURNING/CHARGING");
            }
            wrapper.eq(Drone::getStatus, status.trim());
        }
        if (nestId != null) {
            wrapper.eq(Drone::getNestId, nestId);
        }
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            wrapper.and(w -> w.like(Drone::getCode, k).or().like(Drone::getModel, k));
        }
        wrapper.orderByAsc(Drone::getId);
        Page<Drone> result = droneMapper.selectPage(new Page<>(p.page(), p.size()), wrapper);
        return PageResult.of(buildDroneVOs(result.getRecords()), result.getTotal(), p.page(), p.size());
    }

    /**
     * 无人机详情（H-08）：优先读 {@code winggo:drone:realtime:{id}} 缓存，未命中查库回填。
     *
     * @param id 无人机 id
     * @return 无人机 VO
     */
    public DroneVO getDrone(Long id) {
        String key = CacheService.KEY_DRONE_REALTIME + id;
        DroneVO cached = cacheService.get(key, DroneVO.class);
        if (cached != null) {
            return cached;
        }
        Drone drone = droneMapper.selectById(id);
        if (drone == null) {
            throw new BusinessException(ErrorCode.DRONE_NOT_FOUND);
        }
        DroneVO vo = buildDroneVOs(List.of(drone)).get(0);
        cacheService.set(key, vo, cacheService.droneRealtimeTtlSeconds());
        return vo;
    }

    /**
     * 新增无人机（H-09）：初始 STANDBY、载重 0、无任务；机巢需存在且未达容量上限（70005）。
     *
     * @param request 新增请求
     * @return 无人机 VO
     */
    @Transactional
    public DroneVO createDrone(FleetDtos.DroneCreateRequest request) {
        String code = requireText(request.getCode(), "无人机编号", 30);
        String model = requireText(request.getModel(), "型号", 50);
        if (request.getNestId() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "所属机巢不能为空");
        }
        int maxPayload = validateMaxPayload(request.getMaxPayloadGrams());
        int endurance = request.getRatedEnduranceMinutes() == null ? 30
                : validateEndurance(request.getRatedEnduranceMinutes());
        BigDecimal energy = request.getEnergyPer100Units() == null ? new BigDecimal("2.50")
                : validateEnergyParam(request.getEnergyPer100Units());
        BigDecimal battery = validateBattery(request.getInitialBatteryPercent());
        String remark = optionalNullable(request.getRemark(), "备注", 255);

        // 行锁机巢，串行化并发新增时的容量判断
        DroneNest nest = nestMapper.selectByIdForUpdate(request.getNestId());
        if (nest == null) {
            throw new BusinessException(ErrorCode.NEST_NOT_FOUND);
        }
        if (droneMapper.selectCount(new LambdaQueryWrapper<Drone>().eq(Drone::getCode, code)) > 0) {
            throw new BusinessException(ErrorCode.DRONE_CODE_EXISTS);
        }
        long count = droneMapper.selectCount(new LambdaQueryWrapper<Drone>().eq(Drone::getNestId, nest.getId()));
        if (count >= nest.getCapacity()) {
            throw new BusinessException(ErrorCode.NEST_CAPACITY_FULL);
        }

        Drone drone = new Drone();
        drone.setCode(code);
        drone.setModel(model);
        drone.setNestId(nest.getId());
        drone.setMaxPayloadGrams(maxPayload);
        drone.setRatedEnduranceMinutes(endurance);
        drone.setEnergyPer100Units(energy);
        drone.setBatteryPercent(battery);
        drone.setStatus(DroneStatus.STANDBY.name());
        drone.setCurrentLoadGrams(0);
        drone.setCurrentTaskId(null);
        drone.setRemark(remark);
        drone.setVersion(0);
        try {
            droneMapper.insert(drone);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.DRONE_CODE_EXISTS);
        }
        cacheService.evictDashboard();
        return buildDroneVOs(List.of(droneMapper.selectById(drone.getId()))).get(0);
    }

    /**
     * 修改无人机档案（H-10）：不接收运行态字段；运行中改 nestId → 70015；其他档案可改。
     *
     * @param id      无人机 id
     * @param request 修改请求
     * @return 无人机 VO
     */
    @Transactional
    public DroneVO updateDrone(Long id, FleetDtos.DroneUpdateRequest request) {
        Drone drone = droneMapper.selectById(id);
        if (drone == null) {
            throw new BusinessException(ErrorCode.DRONE_NOT_FOUND);
        }
        LambdaUpdateWrapper<Drone> update = new LambdaUpdateWrapper<Drone>().eq(Drone::getId, id);
        boolean changed = false;
        if (request.getModel() != null) {
            update.set(Drone::getModel, requireText(request.getModel(), "型号", 50));
            changed = true;
        }
        if (request.getNestId() != null && !request.getNestId().equals(drone.getNestId())) {
            if (!DroneStatus.STANDBY.name().equals(drone.getStatus())) {
                throw new BusinessException(ErrorCode.DRONE_RUNNING_NEST_CHANGE);
            }
            DroneNest target = nestMapper.selectByIdForUpdate(request.getNestId());
            if (target == null) {
                throw new BusinessException(ErrorCode.NEST_NOT_FOUND);
            }
            long count = droneMapper.selectCount(new LambdaQueryWrapper<Drone>().eq(Drone::getNestId, target.getId()));
            if (count >= target.getCapacity()) {
                throw new BusinessException(ErrorCode.NEST_CAPACITY_FULL, "目标机巢容量已满");
            }
            update.set(Drone::getNestId, target.getId());
            changed = true;
        }
        if (request.getMaxPayloadGrams() != null) {
            update.set(Drone::getMaxPayloadGrams, validateMaxPayload(request.getMaxPayloadGrams()));
            changed = true;
        }
        if (request.getRatedEnduranceMinutes() != null) {
            update.set(Drone::getRatedEnduranceMinutes, validateEndurance(request.getRatedEnduranceMinutes()));
            changed = true;
        }
        if (request.getEnergyPer100Units() != null) {
            update.set(Drone::getEnergyPer100Units, validateEnergyParam(request.getEnergyPer100Units()));
            changed = true;
        }
        if (request.getRemark() != null) {
            update.set(Drone::getRemark, optionalNullable(request.getRemark(), "备注", 255));
            changed = true;
        }
        if (changed) {
            try {
                droneMapper.update(null, update);
            } catch (DuplicateKeyException e) {
                throw new BusinessException(ErrorCode.DATA_CONFLICT, "无人机档案更新冲突");
            }
        }
        evictFleetCaches(id);
        return buildDroneVOs(List.of(droneMapper.selectById(id))).get(0);
    }

    /**
     * 删除无人机（H-11）：有任何配送任务历史 → 70012；否则物理删除。
     *
     * @param id 无人机 id
     */
    @Transactional
    public void deleteDrone(Long id) {
        Drone drone = droneMapper.selectById(id);
        if (drone == null) {
            throw new BusinessException(ErrorCode.DRONE_NOT_FOUND);
        }
        long tasks = taskMapper.selectCount(new LambdaQueryWrapper<DeliveryTask>().eq(DeliveryTask::getDroneId, id));
        if (tasks > 0) {
            throw new BusinessException(ErrorCode.DRONE_IN_USE);
        }
        try {
            droneMapper.deleteById(id);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.DRONE_IN_USE);
        }
        evictFleetCaches(id);
    }

    // ==================== 内部辅助 ====================

    /**
     * 批量构造机巢 VO（统计无人机总数与可用数）。
     *
     * @param nests 机巢实体
     * @return 机巢 VO
     */
    private List<NestVO> buildNestVOs(List<DroneNest> nests) {
        List<NestVO> result = new ArrayList<>();
        if (nests == null || nests.isEmpty()) {
            return result;
        }
        List<Long> nestIds = nests.stream().map(DroneNest::getId).toList();
        Map<Long, Integer> total = new HashMap<>();
        Map<Long, Integer> standby = new HashMap<>();
        for (Drone drone : droneMapper.selectList(new LambdaQueryWrapper<Drone>().in(Drone::getNestId, nestIds))) {
            total.merge(drone.getNestId(), 1, Integer::sum);
            if (DroneStatus.STANDBY.name().equals(drone.getStatus())) {
                standby.merge(drone.getNestId(), 1, Integer::sum);
            }
        }
        for (DroneNest nest : nests) {
            NestVO vo = new NestVO();
            vo.setId(nest.getId());
            vo.setCode(nest.getCode());
            vo.setName(nest.getName());
            vo.setLocationName(nest.getLocationName());
            vo.setX(NumUtil.round(nest.getX(), 2));
            vo.setY(NumUtil.round(nest.getY(), 2));
            vo.setCapacity(nest.getCapacity());
            vo.setStatus(nest.getStatus());
            vo.setStatusLabel(NestStatus.labelOf(nest.getStatus()));
            vo.setRemark(nest.getRemark());
            vo.setDroneCount(total.getOrDefault(nest.getId(), 0));
            vo.setAvailableDroneCount(NestStatus.ENABLED.name().equals(nest.getStatus())
                    ? standby.getOrDefault(nest.getId(), 0) : 0);
            vo.setCreatedAt(nest.getCreatedAt());
            vo.setUpdatedAt(nest.getUpdatedAt());
            result.add(vo);
        }
        return result;
    }

    /**
     * 批量构造无人机 VO（补机巢名与当前任务/订单信息）。
     *
     * @param drones 无人机实体
     * @return 无人机 VO
     */
    public List<DroneVO> buildDroneVOs(List<Drone> drones) {
        List<DroneVO> result = new ArrayList<>();
        if (drones == null || drones.isEmpty()) {
            return result;
        }
        Set<Long> nestIds = new HashSet<>();
        Set<Long> taskIds = new HashSet<>();
        for (Drone drone : drones) {
            nestIds.add(drone.getNestId());
            if (drone.getCurrentTaskId() != null) {
                taskIds.add(drone.getCurrentTaskId());
            }
        }
        Map<Long, DroneNest> nestMap = new HashMap<>();
        for (DroneNest nest : nestMapper.selectBatchIds(nestIds)) {
            nestMap.put(nest.getId(), nest);
        }
        Map<Long, DeliveryTask> taskMap = new HashMap<>();
        if (!taskIds.isEmpty()) {
            for (DeliveryTask task : taskMapper.selectBatchIds(taskIds)) {
                taskMap.put(task.getId(), task);
            }
        }
        Set<Long> orderIds = new HashSet<>();
        for (DeliveryTask task : taskMap.values()) {
            orderIds.add(task.getOrderId());
        }
        Map<Long, OrderEntity> orderMap = new HashMap<>();
        if (!orderIds.isEmpty()) {
            for (OrderEntity order : orderMapper.selectBatchIds(orderIds)) {
                orderMap.put(order.getId(), order);
            }
        }
        for (Drone drone : drones) {
            DroneVO vo = new DroneVO();
            vo.setId(drone.getId());
            vo.setCode(drone.getCode());
            vo.setModel(drone.getModel());
            vo.setNestId(drone.getNestId());
            DroneNest nest = nestMap.get(drone.getNestId());
            vo.setNestName(nest == null ? null : nest.getName());
            vo.setStatus(drone.getStatus());
            vo.setStatusLabel(DroneStatus.labelOf(drone.getStatus()));
            vo.setBatteryPercent(NumUtil.round(drone.getBatteryPercent(), 2));
            vo.setMaxPayloadGrams(drone.getMaxPayloadGrams());
            vo.setCurrentLoadGrams(drone.getCurrentLoadGrams());
            vo.setRemainingPayloadGrams(drone.getMaxPayloadGrams() - drone.getCurrentLoadGrams());
            vo.setRatedEnduranceMinutes(drone.getRatedEnduranceMinutes());
            vo.setEnergyPer100Units(NumUtil.round(drone.getEnergyPer100Units(), 2));
            vo.setCurrentTaskId(drone.getCurrentTaskId());
            DeliveryTask task = drone.getCurrentTaskId() == null ? null : taskMap.get(drone.getCurrentTaskId());
            if (task != null) {
                vo.setCurrentTaskStatus(task.getStatus());
                OrderEntity order = orderMap.get(task.getOrderId());
                if (order != null) {
                    vo.setCurrentOrderId(order.getId());
                    vo.setCurrentOrderNo(order.getOrderNo());
                }
            }
            vo.setRemark(drone.getRemark());
            vo.setCreatedAt(drone.getCreatedAt());
            vo.setUpdatedAt(drone.getUpdatedAt());
            result.add(vo);
        }
        return result;
    }

    /**
     * 机队/机巢变更后失效相关缓存（无人机实时投影、订单详情中的无人机快照、看板）。
     *
     * @param droneId 指定无人机 id（可空）
     */
    private void evictFleetCaches(Long droneId) {
        cacheService.afterCommit(() -> {
            if (droneId != null) {
                cacheService.delete(CacheService.KEY_DRONE_REALTIME + droneId);
            } else {
                cacheService.deleteByPattern(CacheService.KEY_DRONE_REALTIME + "*");
            }
            cacheService.deleteByPattern(CacheService.KEY_ORDER_DETAIL + "*");
            cacheService.delete(CacheService.KEY_DASHBOARD);
        });
    }

    /**
     * 校验必填文本。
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
     * 校验坐标。
     *
     * @param value 原值
     * @param label 字段名
     * @return 合法坐标
     */
    private BigDecimal coordinate(BigDecimal value, String label) {
        if (value == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "坐标 " + label + " 不能为空");
        }
        if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(new BigDecimal("1000")) > 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "坐标 " + label + " 须在 0–1000 之间");
        }
        return NumUtil.round(value, 2);
    }

    /**
     * 校验机巢容量（1–20）。
     *
     * @param capacity 原值
     * @return 合法容量
     */
    private int validateCapacity(Integer capacity) {
        if (capacity == null || capacity < 1 || capacity > 20) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "机巢容量须为 1–20");
        }
        return capacity;
    }

    /**
     * 校验机巢状态枚举。
     *
     * @param status 原值
     * @return 合法状态
     */
    private String validateNestStatus(String status) {
        String s = status == null ? "" : status.trim();
        if (!NestStatus.isValid(s)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "status 非法，仅支持 ENABLED/DISABLED");
        }
        return s;
    }

    /**
     * 校验最大载重（1–50000g）。
     *
     * @param value 原值
     * @return 合法载重
     */
    private int validateMaxPayload(Integer value) {
        if (value == null || value <= 0 || value > 50000) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "最大载重须为 1–50000g");
        }
        return value;
    }

    /**
     * 校验额定续航（1–1440 分钟）。
     *
     * @param value 原值
     * @return 合法续航
     */
    private int validateEndurance(Integer value) {
        if (value == null || value < 1 || value > 1440) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "额定续航须为 1–1440 分钟");
        }
        return value;
    }

    /**
     * 校验档案耗电参数（仅展示；0.01–999.99）。
     *
     * @param value 原值
     * @return 合法参数
     */
    private BigDecimal validateEnergyParam(BigDecimal value) {
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0 || value.compareTo(new BigDecimal("999.99")) > 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "energyPer100Units 须在 0.01–999.99 之间");
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 校验初始电量（0–100）。
     *
     * @param value 原值
     * @return 合法电量（2 位小数）
     */
    private BigDecimal validateBattery(BigDecimal value) {
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(new BigDecimal("100")) > 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "初始电量须在 0–100 之间");
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
