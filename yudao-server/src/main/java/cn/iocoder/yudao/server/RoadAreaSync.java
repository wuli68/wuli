package cn.iocoder.yudao.server;

import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import java.sql.*;

public class RoadAreaSync {
    public static void main(String[] args) {
        System.out.println("========== 🚀 启动 [道路区域] 原生数据搬运 ==========");
        String dbUrl = "jdbc:mysql://dev.xlingdata.com:3306/mini_twin?useSSL=false&characterEncoding=utf-8";
        String baseUrl = "https://home.gm-robot.com:9104/das-process/road/areas?siteId.equals=100612";

        String sql = "REPLACE INTO online_table_9794 " +
                "(id, name, site_id, pid, area_type, level, polygon, tier_thickness, source_type, user_id, tenant_id) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 508)";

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
                    pstmt.setObject(2, item.getStr("name"));

                    Integer siteId = item.getInt("siteId");
                    pstmt.setObject(3, siteId != null ? siteId : 100612);
                    pstmt.setObject(4, item.getInt("pid"));

                    // 【去除翻译】直接存入原始区域类型 (如 AREA_TYPE)
                    pstmt.setObject(5, item.getStr("areaType"));

                    pstmt.setObject(6, safeDouble(item.getDouble("level")));
                    Object polygonObj = item.get("polygon");
                    pstmt.setObject(7, polygonObj != null ? JSONUtil.toJsonStr(polygonObj) : null);
                    pstmt.setObject(8, item.getStr("tierThickness"));

                    // 【去除翻译】直接存入原始道面来源类型 (如 DM_ShuiNi)
                    pstmt.setObject(9, item.getStr("sourceType"));

                    pstmt.setObject(10, item.getStr("userId"));

                    pstmt.executeUpdate();
                    successCount++;
                }
                if (dataList.size() < 100) break;
                page++;
            }
            System.out.println("✅ 区域数据同步完成，共导入: " + successCount + " 条");
        } catch (Exception e) { e.printStackTrace(); }
    }

    private static Double safeDouble(Double val) {
        if (val == null) return null;
        if (val > 10000000 || val < -10000000) return null;
        return val;
    }
}