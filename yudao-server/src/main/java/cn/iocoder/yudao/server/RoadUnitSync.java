package cn.iocoder.yudao.server;

import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import java.sql.*;

public class RoadUnitSync {
    public static void main(String[] args) {
        System.out.println("========== 🚀 启动 [道路单元] 原生数据搬运 ==========");
        String dbUrl = "jdbc:mysql://dev.xlingdata.com:3306/mini_twin?useSSL=false&characterEncoding=utf-8";

        // 接口参数：精准获取“单元”数据
        String baseUrl = "https://home.gm-robot.com:9104/das-process/road/areas?siteId.equals=100612&areaType.equals=UNIT_TYPE";

        // ✨ 关键修改：表名已经替换为了 online_table_9924
        String sql = "REPLACE INTO online_table_9924 " +
                "(id, name, site_id, user_id, polygon, tenant_id) " +
                "VALUES (?, ?, ?, ?, ?, 508)";

        try (Connection conn = DriverManager.getConnection(dbUrl, "twin", "Twin#123");
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            int page = 1;
            int successCount = 0;

            while (true) {
                String requestUrl = baseUrl + "&page=" + page + "&limit=100";
                System.out.println("➡️ 正在请求第 " + page + " 页单元数据...");

                String responseBody = HttpUtil.get(requestUrl);
                JSONObject jsonResponse = JSONUtil.parseObj(responseBody);
                JSONArray dataList = jsonResponse.getJSONArray("data");

                if (dataList == null || dataList.isEmpty()) break;

                for (int i = 0; i < dataList.size(); i++) {
                    JSONObject item = dataList.getJSONObject(i);

                    pstmt.setObject(1, item.getInt("id"));
                    pstmt.setObject(2, item.getStr("name"));

                    Integer siteId = item.getInt("siteId");
                    pstmt.setObject(3, siteId != null ? siteId : 100612);

                    pstmt.setObject(4, item.getStr("userId"));

                    Object polygonObj = item.get("polygon");
                    pstmt.setObject(5, polygonObj != null ? JSONUtil.toJsonStr(polygonObj) : null);

                    try {
                        pstmt.executeUpdate();
                        successCount++;
                    } catch (Exception e) {
                        System.err.println("  ❌ 单条写入失败 [" + item.getStr("name") + "]: " + e.getMessage());
                    }
                }

                if (dataList.size() < 100) break;
                page++;
            }
            System.out.println("✅ 单元数据同步完成，共导入到 9924 表: " + successCount + " 条");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}