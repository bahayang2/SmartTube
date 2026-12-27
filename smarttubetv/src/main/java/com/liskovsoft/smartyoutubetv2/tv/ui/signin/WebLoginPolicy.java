package com.liskovsoft.smartyoutubetv2.tv.ui.signin;

import java.net.URI;

final class WebLoginPolicy {
    static final String START = "https://passport.bilibili.com/h5-app/passport/login?gourl=https%3A%2F%2Fwww.bilibili.com%2F";

    enum Target { LOGIN, COMPLETE, BLOCK }

    static Target target(String url) {
        if (url == null) return Target.BLOCK;
        final URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException invalid) {
            return Target.BLOCK;
        }
        if (!"https".equals(uri.getScheme()) || uri.getRawUserInfo() != null ||
                (uri.getPort() != -1 && uri.getPort() != 443)) return Target.BLOCK;
        String host = uri.getHost();
        if ("passport.bilibili.com".equals(host) || "account.bilibili.com".equals(host)) {
            return Target.LOGIN;
        }
        if ("www.bilibili.com".equals(host) || "m.bilibili.com".equals(host)) {
            String path = uri.getRawPath();
            if (path.isEmpty() || "/".equals(path)) return Target.COMPLETE;
            if (path.startsWith("/protocal/") || path.startsWith("/blackboard/")) return Target.LOGIN;
        }
        return Target.BLOCK;
    }

    private WebLoginPolicy() {}
}
