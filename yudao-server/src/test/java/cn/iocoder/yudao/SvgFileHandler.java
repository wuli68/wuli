package cn.iocoder.yudao;

import cn.hutool.core.io.FileUtil;

import java.io.File;
import java.util.List;

/**
 * @Auther: louye
 * @Date: 2022/5/24 13:45
 * @Description:
 */
public class SvgFileHandler {
    public static void main(String[] args) {
        System.out.println("============================ starting =====================");
        List<File> files = FileUtil.loopFiles("/Users/louye/guimu/ruoyi-vue-pro-master-v2/yudao-ui-admin-v2/src/assets/icons/svg/");
        for (File file : files) {
            if (file.getName().endsWith("svg")) {
                String fileContent = FileUtil.readUtf8String(file);
                if (!fileContent.contains("><path fill=\"param(fill)\"")) {
                    System.out.println("fileName:" + file.getName());
                    System.out.println("修改前:");
                    System.out.println(fileContent);
                    fileContent = fileContent.replaceAll("><p.+?th","><path fill=\"param(fill)\" fill-opacity=\"param(fill-opacity)\" stroke=\"param(outline)\" stroke-opacity=\"param(outline-opacity)\" stroke-width=\"param(outline-width)\"");
                    System.out.println("修改后:" );
                    System.out.println(fileContent);
                    FileUtil.writeUtf8String(fileContent, file);
                }
            }
        }
        System.out.println("============================ finished =====================");
    }
}
