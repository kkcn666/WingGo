package com.winggo.controller.customer;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winggo.common.Result;
import com.winggo.dto.MerchantDtos;
import com.winggo.service.MerchantService;
import com.winggo.vo.MerchantVO;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 商家入驻申请接口（D-01 / D-02）。
 */
@RestController
@RequestMapping("/v1/merchant-applications")
@RequiredArgsConstructor
public class MerchantApplicationController {

    private final MerchantService merchantService;

    /**
     * 提交/重新提交入驻申请（D-01）：CUSTOMER，或本人有被驳回申请的 MERCHANT。
     *
     * @param request 申请请求
     * @return 商家 VO（PENDING）
     */
    @PostMapping
    public Result<MerchantVO> submit(@Valid @RequestBody MerchantDtos.MerchantApplicationRequest request) {
        return Result.success(merchantService.submitApplication(request));
    }

    /**
     * 查看本人入驻申请/商家档案（D-02，无则 data=null）。
     *
     * @return 商家 VO 或 null
     */
    @GetMapping("/mine")
    public Result<MerchantVO> mine() {
        return Result.success(merchantService.getMyApplication());
    }
}
