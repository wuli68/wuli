package cn.iocoder.yudao.module.shop.controller.app.vo;

/**
 * @Auther: duke
 * @Date: 2023/4/13 16:53
 * @Description:
 */

public class OpenIdJson {
    private String openid;
    private String session_key;

    public String getOpenid() {
        return openid;
    }

    public void setOpenid(String openid) {
        this.openid = openid;
    }

    public String getSession_key() {
        return session_key;
    }

    public void setSession_key(String session_key) {
        this.session_key = session_key;
    }
}