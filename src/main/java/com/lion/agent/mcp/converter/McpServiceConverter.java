package com.lion.agent.mcp.converter;

import com.lion.agent.mcp.dto.McpServiceDTO;
import com.lion.agent.mcp.entity.McpServiceEntity;
import com.lion.agent.mcp.vo.McpServiceVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * MCP 服务 Entity/VO/DTO 统一转换(MapStruct)。
 * command/headers/env 是「JSON 文本 <-> 结构化对象 + 加解密」的业务转换,
 * 不属于字段拷贝, 由 Service 在转换后补填(与 ModelConfigConverter 的脱敏同理)。
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface McpServiceConverter {

    @Mapping(target = "command", ignore = true)
    @Mapping(target = "headers", ignore = true)
    @Mapping(target = "env", ignore = true)
    McpServiceVO toVO(McpServiceEntity e);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "command", ignore = true)
    @Mapping(target = "headersCipher", ignore = true)
    @Mapping(target = "envJson", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "lastError", ignore = true)
    @Mapping(target = "toolCount", ignore = true)
    @Mapping(target = "lastTestTime", ignore = true)
    @Mapping(target = "createBy", ignore = true)
    @Mapping(target = "createTime", ignore = true)
    @Mapping(target = "updateTime", ignore = true)
    McpServiceEntity toEntity(McpServiceDTO dto);
}