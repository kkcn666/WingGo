package com.winggo.controller.admin;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.PageResult;
import com.winggo.common.Result;
import com.winggo.dto.MerchantDtos;
import com.winggo.security.RequireRole;
import com.winggo.service.MerchantService;
import com.winggo.vo.MerchantVO;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 管理员商家审核接口（D-03 ~ D-05）。
 */
@RestController
@RequestMapping("/v1/admin/merchants")
@RequireRole("ADMIN")
@RequiredArgsConstructor
public class AdminMerchantController {

    private final MerchantService merchantService;

    /**
     * 分页查询商家/入驻申请（D-03）。
     *
     * @param page    页码
     * @param size    每页条数
     * @param status  审核状态筛选
     * @param keyword 店名/联系人/联系电话关键字
     * @return 分页商家
     */
    @GetMapping
    public Result<PageResult<MerchantVO>> list(@RequestParam(value = "page", required = false) Integer page,
                                               @RequestParam(value = "size", required = false) Integer size,
                                               @RequestParam(value = "status", required = false) String status,
                                               @RequestParam(value = "keyword", required = false) String keyword) {
        return Result.success(merchantService.adminList(page, size, status, keyword));
    }

    /**
     * 商家详情（D-04）。
     *
     * @param id 商家 id
     * @return 商家 VO
     */
    @GetMapping("/{id}")
    public Result<MerchantVO> get(@PathVariable("id") Long id) {
        return Result.success(merchantService.adminGet(id));
    }

    /**
     * 审核入驻申请（D-05）：仅 PENDING 可审；驳回必填原因；通过时提升 owner 角色为 MERCHANT。
     *
     * @param id      商家 id
     * @param request 审核请求
     * @return 审核后的商家
     */
    @PostMapping("/{id}/audit")
    public Result<MerchantVO> audit(@PathVariable("id") Long id,
                                    @Valid @RequestBody MerchantDtos.AuditRequest request) {
        return Result.success(merchantService.audit(id, request));
    }
}
