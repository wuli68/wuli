package cn.iocoder.yudao.server.framework.font;


import lombok.extern.log4j.Log4j;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import javax.annotation.PostConstruct;
import java.awt.*;
import java.io.InputStream;

/**
 * 启动时自动注册所有字体到 JVM
 */
@Slf4j
@Configuration
public class FontAutoRegistrar {

    /** 匹配 resources/fonts/ 下的所有字体文件（支持大写 TTF） */
    private static final String FONT_PATTERN = "classpath:/fonts/*.{ttf,TTF,ttc,otf}";

    @PostConstruct
    public void registerAllFonts() throws Exception {
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();

        Resource[] resources = resolver.getResources(FONT_PATTERN);
        if (resources.length == 0) {
            System.err.println("[Font] 未发现任何字体资源，路径：" + FONT_PATTERN);
            return;
        }

        for (Resource res : resources) {
            try (InputStream is = res.getInputStream()) {
                Font font = Font.createFont(Font.TRUETYPE_FONT, is);
                ge.registerFont(font);
                log.info("[Font] 已注册字体：{} ← {}", font.getFontName(), res.getFilename());
            } catch (Exception e) {
                log.warn("[Font] 注册失败：{} → {}", res.getFilename(), e.getMessage());
            }
        }
    }
}
