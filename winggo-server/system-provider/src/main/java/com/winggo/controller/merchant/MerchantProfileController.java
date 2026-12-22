package com.winggo.controller.merchant;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.Result;
import com.winggo.dto.MerchantDtos;
import com.winggo.security.RequireRole;
import com.winggo.service.MerchantService;
import com.winggo.vo.MerchantVO;

import lombok.RequiredArgsConstructor;

/**
 * 商家本人资料接口（D-06 / D-07）。
 *
 * <p>GET 允许所有角色为 MERCHANT 的账号（含待审核/已驳回）；PUT 仅已通过审核商家可改（否则 40001）。</p>
 */
@RestController
@RequestMapping("/v1/merchant/profile")
@RequireRole("MERCHANT")
@RequiredArgsConstructor
public class MerchantProfileController {

    private final MerchantService merchantService;

    /**
     * 查询本人商家档案（D-06）。
     *
     * @return 商家 VO
     */
    @GetMapping
    public Result<MerchantVO> get() {
        return Result.success(merchantService.getProfile());
    }

    /**
     * 修改本人商家资料（D-07，不改变审核状态）。
     *
     * @param request 修改请求
     * @return 更新后的商家 VO
     */
    @PutMapping
    public Result<MerchantVO> update(@RequestBody MerchantDtos.MerchantUpdateRequest request) {
        return Result.success(merchantService.updateProfile(request));
    }
}
