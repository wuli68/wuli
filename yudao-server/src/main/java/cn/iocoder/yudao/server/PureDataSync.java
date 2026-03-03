package cn.iocoder.yudao.server;

import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;

public class PureDataSync {

    public static void main(String[] args) {
        System.out.println("========== 🚀 启动 [表观病害] 双项目数据联合搬运 ==========");

        // 1. 数据库连接信息
        String dbUrl = "jdbc:mysql://dev.xlingdata.com:3306/mini_twin?useSSL=false&characterEncoding=utf-8";
        String dbUser = "twin";
        String dbPwd = "Twin#123";

        // ✨ 核心机制：把你需要同时导入的两个项目 ID 放在这个数组里
        int[] projectIds = {105375, 105439};

        // 2. SQL 写入语句 (绑定租户 508)
        String sql = "INSERT INTO online_table_9800 " +
                "(record_id, name, project_id, area, longitude, latitude, dis_severity, dis_type, up_down, line_length, line_width, offset_value, tenant_id) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 508)";

        try (Connection conn = DriverManager.getConnection(dbUrl, dbUser, dbPwd);
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            int totalSuccessCount = 0; // 统计两个项目的总条数

            // ✨ 开始循环：依次处理数组里的每一个项目 ID
            for (int projectId : projectIds) {
                System.out.println("\n🌟 ---------------- 开始拉取项目 [" + projectId + "] 的数据 ---------------- 🌟");

                // 动态拼接当前正在处理的项目 ID
                String baseUrl = "https://home.gm-robot.com:9104/das-process/disease/query/surf?scope=project&value=" + projectId;

                int page = 1;
                int limit = 100;
                int projectSuccessCount = 0;

                while (true) {
                    String requestUrl = baseUrl + "&page=" + page + "&limit=" + limit;
                    System.out.println("➡️ 正在请求项目 " + projectId + " 的第 " + page + " 页数据...");

                    try {
                        String responseBody = HttpUtil.get(requestUrl);
                        JSONObject jsonResponse = JSONUtil.parseObj(responseBody);

                        if (jsonResponse.getInt("code") == 0) {
                            JSONArray dataList = jsonResponse.getJSONArray("data");
                            if (dataList == null || dataList.isEmpty()) {
                                break;
                            }

                            for (int i = 0; i < dataList.size(); i++) {
                                JSONObject item = dataList.getJSONObject(i);

                                pstmt.setObject(1, item.getInt("id"));
                                pstmt.setObject(2, item.getStr("name"));
                                pstmt.setObject(3, item.getInt("projectId")); // 这里会自动写入对应的 105375 或 105439
                                pstmt.setObject(4, safeDouble(item.getDouble("area")));
                                pstmt.setObject(5, safeDouble(item.getDouble("longitude")));
                                pstmt.setObject(6, safeDouble(item.getDouble("latitude")));

                                // 完美保留：精准翻译严重程度
                                String severity = item.getStr("severity");
                                String severityCn = severity;
                                if ("DL_NORMAL".equalsIgnoreCase(severity)) {
                                    severityCn = "轻度";
                                } else if ("DL_LIGHT".equalsIgnoreCase(severity)) {
                                    severityCn = "轻微";
                                } else if ("DL_MEDIUM".equalsIgnoreCase(severity)) {
                                    severityCn = "中度";
                                } else if ("DL_HEAVY".equalsIgnoreCase(severity)) {
                                    severityCn = "重度";
                                }
                                pstmt.setObject(7, severityCn);

                                // 完美保留：病害类型提取中文 label
                                String disTypeVal = null;
                                JSONObject disTypeObj = item.getJSONObject("disType");
                                if (disTypeObj != null && disTypeObj.containsKey("label")) {
                                    disTypeVal = disTypeObj.getStr("label");
                                }
                                pstmt.setObject(8, disTypeVal);

                                // 上下行
                                String upDownVal = null;
                                if (item.containsKey("upDown")) upDownVal = item.getStr("upDown");
                                else if (item.containsKey("direction")) upDownVal = item.getStr("direction");
                                if ("0".equals(upDownVal)) upDownVal = "上行";
                                else if ("1".equals(upDownVal)) upDownVal = "下行";
                                pstmt.setObject(9, upDownVal);

                                // 长度、宽度、偏移 (安全过滤脏数据)
                                Double length = item.getDouble("length") != null ? item.getDouble("length") : item.getDouble("lineLength");
                                pstmt.setObject(10, safeDouble(length));

                                Double width = item.getDouble("width") != null ? item.getDouble("width") : item.getDouble("lineWidth");
                                pstmt.setObject(11, safeDouble(width));

                                Double offset = item.getDouble("offset") != null ? item.getDouble("offset") : item.getDouble("offsetValue");
                                pstmt.setObject(12, safeDouble(offset));

                                try {
                                    pstmt.executeUpdate();
                                    projectSuccessCount++;
                                    totalSuccessCount++;
                                } catch (Exception e) {
                                    System.err.println("  ❌ 单条写入失败: " + e.getMessage());
                                }
                            }

                            // 提前判断当前项目是否抓取结束
                            if (dataList.size() < limit) {
                                break;
                            }
                            page++;
                        } else {
                            System.err.println("接口返回错误：" + jsonResponse.getStr("msg"));
                            break;
                        }
                    } catch (Exception e) {
                        System.err.println("网络或解析异常：" + e.getMessage());
                        break;
                    }
                }
                System.out.println("✅ 项目 [" + projectId + "] 搬运结束！共导入: " + projectSuccessCount + " 条\n");
            }

            System.out.println("🎉 所有项目数据联合搬运彻底完成！双项目总计成功导入: " + totalSuccessCount + " 条");

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * 过滤极端的脏数据，保护数据库
     */
    private static Double safeDouble(Double val) {
        if (val == null) return null;
        if (val > 10000000 || val < -10000000) {
            return null;
        }
        return val;
    }
}