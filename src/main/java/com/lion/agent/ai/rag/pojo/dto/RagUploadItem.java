package com.lion.agent.ai.rag.pojo.dto;

/**
 * 批量上传的单文件载荷(Controller 从 MultipartFile 转换, Service 层不依赖 web 类型)
 *
 * @param fileName     原始文件名(带扩展名)
 * @param fileSize      文件大小(字节)
 * @param data          文件二进制内容
 * @param collectionId  所属库 id(0 = 默认知识库)
 */
public record RagUploadItem(String fileName, long fileSize, byte[] data, Long collectionId) {
}
