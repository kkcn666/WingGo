package com.winggo.controller.customer;

import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.Result;
import com.winggo.dto.AddressDtos;
import com.winggo.security.RequireRole;
import com.winggo.service.AddressService;
import com.winggo.vo.AddressVO;

import lombok.RequiredArgsConstructor;

/**
 * 消费者地址接口（B-01 ~ B-05，仅 CUSTOMER 且仅本人数据）。
 */
@RestController
@RequestMapping("/v1/addresses")
@RequireRole("CUSTOMER")
@RequiredArgsConstructor
public class AddressController {

    private final AddressService addressService;

    /**
     * 地址列表（B-01）：默认地址优先，再按 id 倒序。
     *
     * @return 地址列表
     */
    @GetMapping
    public Result<List<AddressVO>> list() {
        return Result.success(addressService.list());
    }

    /**
     * 新增地址（B-02）。
     *
     * @param request 地址请求
     * @return 新地址
     */
    @PostMapping
    public Result<AddressVO> create(@RequestBody AddressDtos.AddressRequest request) {
        return Result.success(addressService.create(request));
    }

    /**
     * 修改地址（B-03，可部分字段缺省）。
     *
     * @param id      地址 id
     * @param request 地址请求
     * @return 更新后的地址
     */
    @PutMapping("/{id}")
    public Result<AddressVO> update(@PathVariable("id") Long id, @RequestBody AddressDtos.AddressRequest request) {
        return Result.success(addressService.update(id, request));
    }

    /**
     * 删除地址（B-04）；删除默认地址后自动把剩余第一条设为默认。
     *
     * @param id 地址 id
     * @return 空数据成功响应
     */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable("id") Long id) {
        addressService.delete(id);
        return Result.success();
    }

    /**
     * 设为默认地址（B-05）。
     *
     * @param id 地址 id
     * @return 更新后的地址
     */
    @PutMapping("/{id}/default")
    public Result<AddressVO> setDefault(@PathVariable("id") Long id) {
        return Result.success(addressService.setDefault(id));
    }
}
