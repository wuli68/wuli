package cn.iocoder.yudao.server;

import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import java.sql.*;

public class RoadPlateSync {
    public static void main(String[] args) {
        System.out.println("========== 🚀 启动 [道路板块] 原生数据搬运 ==========");
        String dbUrl = "jdbc:mysql://dev.xlingdata.com:3306/mini_twin?useSSL=false&characterEncoding=utf-8";
        // 精准锁定站点 100612 和项目 105375
        String baseUrl = "https://home.gm-robot.com:9104/das-process/road/plates?siteId.equals=100612&projectId.equals=105375";

        String sql = "REPLACE INTO online_table_9798 " +
                "(id, serial_number, site_id, user_id, polygon, project_id, pid, tier_thickness, " +
                "check_strength, current_strength, build_time, build_vendor, line_width, line_length, " +
                "surf_pic_url, center_point, tenant_id) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 508)";

        try (Connection conn = DriverManager.getConnection(dbUrl, "twin", "Twin#123");
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            int page = 1;
            int successCount = 0;
            while (true) {
                String responseBody = HttpUtil.get(baseUrl + "&page=" + page + "&limit=100");
                JSONObject jsonResponse = JSONUtil.parseObj(responseBody);
                JSONArray dataList = jsonResponse.getJSONArray("data");
                if (dataList == null || dataList.isEmpty()) break;

                for (int i = 0; i < dataList.size(); i++) {
                    JSONObject item = dataList.getJSONObject(i);
                    pstmt.setObject(1, item.getInt("id"));
                    pstmt.setObject(2, item.getStr("serialNumber"));

                    Integer siteId = item.getInt("siteId");
                    pstmt.setObject(3, siteId != null ? siteId : 100612);

                    pstmt.setObject(4, item.getStr("userId"));
                    Object polygonObj = item.get("polygon");
                    pstmt.setObject(5, polygonObj != null ? JSONUtil.toJsonStr(polygonObj) : null);
                    pstmt.setObject(6, item.getInt("projectId"));
                    pstmt.setObject(7, item.getInt("pid"));
                    pstmt.setObject(8, item.getStr("tierThickness"));

                    pstmt.setObject(9, safeDouble(item.getDouble("checkStrength")));
                    pstmt.setObject(10, safeDouble(item.getDouble("currentStrength")));

                    pstmt.setObject(11, item.getStr("buildTime"));
                    pstmt.setObject(12, item.getStr("buildVendor"));

                    Double width = item.getDouble("width") != null ? item.getDouble("width") : item.getDouble("lineWidth");
                    pstmt.setObject(13, safeDouble(width));
                    Double length = item.getDouble("length") != null ? item.getDouble("length") : item.getDouble("lineLength");
                    pstmt.setObject(14, safeDouble(length));

                    pstmt.setObject(15, item.getStr("surfPicUrl"));
                    pstmt.setObject(16, item.getStr("centerPoint"));

                    pstmt.executeUpdate();
                    successCount++;
                }
                if (dataList.size() < 100) break;
                page++;
            }
            System.out.println("✅ 板块数据同步完成，共导入: " + successCount + " 条");
        } catch (Exception e) { e.printStackTrace(); }
    }

    private static Double safeDouble(Double val) {
        if (val == null) return null;
        if (val > 10000000 || val < -10000000) return null;
        return val;
    }
}