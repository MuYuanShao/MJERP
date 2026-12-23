package com.jsh.erp.service;

import com.jsh.erp.exception.BusinessRunTimeException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.*;

/** One request uses exactly one post. Never combine actions of one post with another post's depots. */
public final class JobAccess {
    public static final String KEY = JobAccess.class.getName();
    public final long tenant;
    public final long user;
    public final Set<Long> depots = new LinkedHashSet<>();
    public final Set<Long> destinations = new LinkedHashSet<>();
    public final Set<Long> creators = new LinkedHashSet<>();
    public final Set<String> rights = new LinkedHashSet<>();
    public boolean enterprise;
    public boolean restrictCreators;

    public JobAccess(long tenant, long user) {
        this.tenant = tenant;
        this.user = user;
    }

    public static JobAccess current() {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        return request == null ? null : (JobAccess) request.getAttribute(KEY, RequestAttributes.SCOPE_REQUEST);
    }

    public static void require(boolean condition) {
        if (!condition) throw new BusinessRunTimeException(403, "当前岗位没有该操作或数据权限，请核对岗位和仓库范围");
    }

    public boolean canReadOrigin(Long id, Long creator) {
        return (!restrictCreators || creators.contains(creator)) &&
                (id == null ? enterprise : depots.contains(id));
    }

    public boolean canReceive(Long id) {
        return depots.contains(id) || destinations.contains(id);
    }

    public Set<Long> getReceivers() {
        Set<Long> result = new LinkedHashSet<>(depots);
        result.addAll(destinations);
        return result;
    }

    public void requirePaymentDraft(String status) {
        require(enterprise && !restrictCreators && rights.contains("FINANCE") && rights.contains("PAY"));
        require(status == null || status.isEmpty() || "0".equals(status));
    }

    public void requireApprover(Long creator) {
        require(rights.contains("APPROVE") && creator != null && creator != user);
    }

    public String buttons(String url, String original) {
        if (original == null) return "";
        boolean finance = url != null && url.startsWith("/financial/");
        boolean inventory = url != null && url.startsWith("/bill/");
        StringJoiner visible = new StringJoiner(",");
        for (String code : original.split(",")) {
            if (code.equals("1") && !rights.contains(finance ? "PAY" : inventory ? "WRITE" : "ADMIN")) continue;
            if ((code.equals("2") || code.equals("7")) && !rights.contains("APPROVE")) continue;
            if (code.equals("3") && !rights.contains("EXPORT")) continue;
            if (code.equals("4") && !rights.contains("ADMIN")) continue;
            if (code.equals("6") && !rights.contains("WRITE")) continue;
            visible.add(code);
        }
        return visible.toString();
    }
}
