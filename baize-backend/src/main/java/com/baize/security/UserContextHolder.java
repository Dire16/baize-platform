package com.baize.security;

import com.baize.common.BizException;
import com.baize.common.ErrorCode;

public final class UserContextHolder {
    private static final ThreadLocal<UserContext> HOLDER = new ThreadLocal<>();

    private UserContextHolder() {
    }

    public static void set(UserContext ctx) {
        HOLDER.set(ctx);
    }

    public static UserContext get() {
        return HOLDER.get();
    }

    public static UserContext require() {
        UserContext ctx = HOLDER.get();
        if (ctx == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, ErrorCode.UNAUTHORIZED.getDefaultMessage());
        }
        return ctx;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
