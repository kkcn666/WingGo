package com.winggo.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winggo.entity.Merchant;

/**
 * 商家档案 Mapper。
 */
@Mapper
public interface MerchantMapper extends BaseMapper<Merchant> {
}
