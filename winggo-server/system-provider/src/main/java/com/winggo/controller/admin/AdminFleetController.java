package com.winggo.controller.admin;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.PageResult;
import com.winggo.common.Result;
import com.winggo.dto.FleetDtos;
import com.winggo.security.RequireRole;
import com.winggo.service.FleetService;
import com.winggo.vo.DroneVO;
import com.winggo.vo.NestVO;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 管理员机队与机巢管理接口（H-01 ~ H-11）。
 */
@RestController
@RequestMapping("/v1/admin")
@RequireRole("ADMIN")
@RequiredArgsConstructor
public class AdminFleetController {

    private final FleetService fleetService;

    // ---------- 机巢 ----------

    /**
     * 机巢分页列表（H-01）。
     *
     * @param page    页码
     * @param size    每页条数
     * @param keyword 编号/名称/位置关键字
     * @param status  状态筛选
     * @return 分页机巢
     */
    @GetMapping("/nests")
    public Result<PageResult<NestVO>> listNests(@RequestParam(value = "page", required = false) Integer page,
                                                @RequestParam(value = "size", required = false) Integer size,
                                                @RequestParam(value = "keyword", required = false) String keyword,
                                                @RequestParam(value = "status", required = false) String status) {
        return Result.success(fleetService.listNests(page, size, keyword, status));
    }

    /**
     * 机巢详情（H-02）。
     *
     * @param id 机巢 id
     * @return 机巢 VO
     */
    @GetMapping("/nests/{id}")
    public Result<NestVO> getNest(@PathVariable("id") Long id) {
        return Result.success(fleetService.getNest(id));
    }

    /**
     * 新增机巢（H-03）。
     *
     * @param request 机巢请求
     * @return 机巢 VO
     */
    @PostMapping("/nests")
    public Result<NestVO> createNest(@RequestBody FleetDtos.NestRequest request) {
        return Result.success(fleetService.createNest(request));
    }

    /**
     * 修改机巢（H-04）。
     *
     * @param id      机巢 id
     * @param request 机巢请求
     * @return 机巢 VO
     */
    @PutMapping("/nests/{id}")
    public Result<NestVO> updateNest(@PathVariable("id") Long id, @RequestBody FleetDtos.NestRequest request) {
        return Result.success(fleetService.updateNest(id, request));
    }

    /**
     * 机巢启停（H-05）。
     *
     * @param id      机巢 id
     * @param request 状态请求
     * @return 机巢 VO
     */
    @PatchMapping("/nests/{id}/status")
    public Result<NestVO> updateNestStatus(@PathVariable("id") Long id,
                                           @Valid @RequestBody FleetDtos.NestStatusRequest request) {
        return Result.success(fleetService.updateNestStatus(id, request));
    }

    /**
     * 删除机巢（H-06）：仍被引用 → 70003。
     *
     * @param id 机巢 id
     * @return 空数据成功响应
     */
    @DeleteMapping("/nests/{id}")
    public Result<Void> deleteNest(@PathVariable("id") Long id) {
        fleetService.deleteNest(id);
        return Result.success();
    }

    // ---------- 无人机 ----------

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
    @GetMapping("/drones")
    public Result<PageResult<DroneVO>> listDrones(@RequestParam(value = "page", required = false) Integer page,
                                                  @RequestParam(value = "size", required = false) Integer size,
                                                  @RequestParam(value = "status", required = false) String status,
                                                  @RequestParam(value = "nestId", required = false) Long nestId,
                                                  @RequestParam(value = "keyword", required = false) String keyword) {
        return Result.success(fleetService.listDrones(page, size, status, nestId, keyword));
    }

    /**
     * 无人机详情（H-08，优先读实时投影缓存）。
     *
     * @param id 无人机 id
     * @return 无人机 VO
     */
    @GetMapping("/drones/{id}")
    public Result<DroneVO> getDrone(@PathVariable("id") Long id) {
        return Result.success(fleetService.getDrone(id));
    }

    /**
     * 新增无人机（H-09）：初始 STANDBY；机巢容量满 → 70005。
     *
     * @param request 新增请求
     * @return 无人机 VO
     */
    @PostMapping("/drones")
    public Result<DroneVO> createDrone(@RequestBody FleetDtos.DroneCreateRequest request) {
        return Result.success(fleetService.createDrone(request));
    }

    /**
     * 修改无人机档案（H-10）：不改变任何运行态字段；运行中改巢 → 70015。
     *
     * @param id      无人机 id
     * @param request 修改请求
     * @return 无人机 VO
     */
    @PutMapping("/drones/{id}")
    public Result<DroneVO> updateDrone(@PathVariable("id") Long id,
                                       @RequestBody FleetDtos.DroneUpdateRequest request) {
        return Result.success(fleetService.updateDrone(id, request));
    }

    /**
     * 删除无人机（H-11）：存在任务历史 → 70012。
     *
     * @param id 无人机 id
     * @return 空数据成功响应
     */
    @DeleteMapping("/drones/{id}")
    public Result<Void> deleteDrone(@PathVariable("id") Long id) {
        fleetService.deleteDrone(id);
        return Result.success();
    }
}
