package com.lion.agent.common.converter;

import com.lion.agent.model.ModelKeyCipher;
import com.lion.agent.model.entity.ModelConfigEntity;
import com.lion.agent.model.vo.ModelConfigVO;
import lombok.extern.slf4j.Slf4j;
import org.mapstruct.AfterMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 模型配置 Entity -> VO 统一转换(MapStruct 编译期生成实现)。
 * 关键点: apiKeyMasked 不能自动映射 —— 需先解密密文再脱敏(前3后4), 明文/密文永不回传前端,
 * 因此 ignore 自动映射, 统一走 @AfterMapping 后处理, 脱敏逻辑收敛在转换层。
 */
@Slf4j
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.IGNORE)
public abstract class ModelConfigConverter {

    /** 密钥加解密组件(仅用于脱敏前解密, 不输出明文) */
    @Autowired
    protected ModelKeyCipher cipher;

    /** 实体 -> 模型配置 VO; 脱敏字段由 @AfterMapping 填充 */
    @Mapping(target = "apiKeyMasked", ignore = true)
    public abstract ModelConfigVO toVO(ModelConfigEntity e);

    /** 脱敏后处理: 解密 -> mask; 解密失败(如更换了加密密钥)给空占位, 不阻断列表 */
    @AfterMapping
    void maskApiKey(ModelConfigEntity e, @MappingTarget ModelConfigVO vo) {
        vo.setApiKeyMasked(ModelConfigVO.mask(safeDecrypt(e.getApiKeyCipher())));
    }

    private String safeDecrypt(String cipherText) {
        try {
            return cipher.decrypt(cipherText);
        } catch (Exception ex) {
            log.warn("模型密钥解密失败(可能更换了加密密钥): {}", ex.getMessage());
            return "";
        }
    }
}
