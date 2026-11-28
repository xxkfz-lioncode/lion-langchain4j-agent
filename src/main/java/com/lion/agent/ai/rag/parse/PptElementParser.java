package com.lion.agent.ai.rag.parse;

import com.lion.agent.ai.rag.storage.FileStorage;
import com.lion.agent.ai.rag.util.RagUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.sl.usermodel.Placeholder;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFPictureData;
import org.apache.poi.xslf.usermodel.XSLFPictureShape;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTableCell;
import org.apache.poi.xslf.usermodel.XSLFTableRow;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.awt.Dimension;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * PowerPoint(.pptx) 解析器: POI XSLF 按幻灯片顺序解析。
 * <p>
 * 每张幻灯片 = 一个「章节」(幻灯片序号复用 page 字段, 片段抽屉的「第 N 页」即第 N 张幻灯片):
 * <ul>
 *   <li>标题占位符(TITLE/CENTER_TITLE) → TITLE 元素(层级 1), 维护章节路径; 无标题占位的幻灯片不产出标题;</li>
 *   <li>普通文本框 → 段落(整体文本, 换行保留);</li>
 *   <li>表格(XSLFTable) → Markdown 表格, 与 docx/xlsx 表格同等待遇(整表原子, 超长由 StructureChunker 重复表头分块);</li>
 *   <li>内嵌图片 → FileStorage 落盘 + IMAGE 元素(恒定提取, 落 rag_image; 描述由 VLM 看图说话自动生成)。</li>
 * </ul>
 * 老版二进制 .ppt(HSLF) 不支持 —— RagUtils.typeOf 对 ppt 明确返回 unsupported, 上传即拦截。
 */
@Slf4j
@Component
public class PptElementParser implements ElementParser {

    /** 图片最小边(px): 小于此视为图标/装饰, 跳过(与 PDF 解析器同一标准) */
    private static final int MIN_IMAGE_EDGE = 60;
    /** 图片最大像素面积(如 40MP): 超大图片内存风险, 跳过 */
    private static final long MAX_IMAGE_PIXELS = 40_000_000L;
    /** 单图字节上限: 超大不入库 */
    private static final int MAX_IMAGE_BYTES = 10 * 1024 * 1024;

    /** 激活存储: 图片统一落"新上传走激活存储"的同一去处(local/minio 随配置) */
    private final FileStorage activeStorage;

    public PptElementParser(List<FileStorage> storageImpls,
                            @Value("${lion.rag.storage-type:local}") String activeStorageType) {
        // local/minio 两个实现同时注册为 Bean, 按激活配置挑选(与 PdfElementParser/RagParseWorker 一致)
        this.activeStorage = storageImpls.stream()
                .filter(s -> activeStorageType.equals(s.type()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知的存储方式: " + activeStorageType));
    }

    @Override
    public List<DocElement> parse(ParseContext ctx) throws Exception {
        List<DocElement> elements = new ArrayList<>();
        String baseName = FileStorage.sanitizeFileName(ctx.getFileName()) + "_slide";
        try (XMLSlideShow ppt = new XMLSlideShow(new ByteArrayInputStream(ctx.getData()))) {
            int slideNo = 0;
            for (XSLFSlide slide : ppt.getSlides()) {
                slideNo++;
                Integer page = slideNo;
                int imgSeq = 0;
                for (XSLFShape shape : slide.getShapes()) {
                    if (shape instanceof XSLFTable table) {
                        String md = toMarkdown(table);
                        if (md != null) {
                            elements.add(DocElement.table(md, page));
                        }
                    } else if (shape instanceof XSLFTextShape ts) {
                        String text = ts.getText();
                        if (text == null || text.isBlank()) {
                            continue;
                        }
                        if (isTitlePlaceholder(ts)) {
                            elements.add(DocElement.title(text.strip(), 1, page));
                        } else {
                            elements.add(DocElement.paragraph(text.strip(), page));
                        }
                    } else if (shape instanceof XSLFPictureShape pic) {
                        DocElement img = extractImage(pic, ctx, baseName, slideNo, ++imgSeq, page);
                        if (img != null) {
                            elements.add(img);
                        }
                    }
                }
            }
        }
        if (elements.isEmpty()) {
            throw new IllegalStateException("PPT 没有可提取的内容(无文本/表格/图片)");
        }
        return elements;
    }

    /** 标题占位符识别(TITLE/居中标题): 只作为章节标题, 不重复进正文 */
    private boolean isTitlePlaceholder(XSLFTextShape ts) {
        Placeholder ph = ts.getTextType();
        return ph == Placeholder.TITLE || ph == Placeholder.CENTERED_TITLE;
    }

    /** 表格 → Markdown 原文: 列数按最大列数对齐, 分隔行插在首行后(与 docx 解析器同规则) */
    private String toMarkdown(XSLFTable table) {
        List<XSLFTableRow> rows = table.getRows();
        if (rows.isEmpty()) {
            return null;
        }
        int cols = rows.stream().mapToInt(r -> r.getCells().size()).max().orElse(0);
        if (cols == 0) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < rows.size(); r++) {
            List<XSLFTableCell> cells = rows.get(r).getCells();
            sb.append('|');
            for (int c = 0; c < cols; c++) {
                String cell = c < cells.size() ? cellText(cells.get(c)) : "";
                sb.append(' ').append(cell).append(' ').append('|');
            }
            sb.append('\n');
            if (r == 0) {
                sb.append('|').append(" --- |".repeat(cols)).append('\n');
            }
        }
        return sb.toString().strip();
    }

    /** 单元格文本: 换行折叠为空格, 竖线转义(与 docx 解析器同规则) */
    private String cellText(XSLFTableCell cell) {
        String text = cell.getText();
        if (text == null) {
            return "";
        }
        return text.replace("\r", " ").replace("\n", " ")
                .replace("|", "\\|").strip();
    }

    /**
     * 提取图片: XSLFPictureData 原始字节直接落盘(不重编码)。
     * 过滤: 过小(<60px 图标/装饰)、超大(>40MP 或 >10MB)、无尺寸信息时仅按字节大小兜底。
     */
    private DocElement extractImage(XSLFPictureShape pic, ParseContext ctx,
                                    String baseName, int slideNo, int seq, Integer page) {
        try {
            XSLFPictureData data = pic.getPictureData();
            if (data == null) {
                return null;
            }
            byte[] bytes = data.getData();
            if (bytes == null || bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES) {
                return null;
            }
            Dimension dim = data.getImageDimension();
            int w = dim == null ? 0 : dim.width;
            int h = dim == null ? 0 : dim.height;
            if (w > 0 && h > 0 && (w < MIN_IMAGE_EDGE || h < MIN_IMAGE_EDGE
                    || (long) w * h > MAX_IMAGE_PIXELS)) {
                return null;
            }
            String ext = data.suggestFileExtension();
            if (ext.isBlank()) {
                ext = "png";
            }
            String fileName = baseName + slideNo + "_img" + seq + "." + ext;
            String objectKey = activeStorage.save(ctx.getDocId(), fileName, bytes);
            String mime = data.getContentType() == null || data.getContentType().isBlank()
                    ? "image/png" : data.getContentType();
            return DocElement.image(fileName, objectKey, mime,
                    w > 0 ? w : null, h > 0 ? h : null, page);
        } catch (Exception e) {
            log.debug("PPT 第 {} 张幻灯片图片提取跳过: {}", slideNo, RagUtils.rootMessage(e));
            return null;
        }
    }
}
