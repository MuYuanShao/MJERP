package com.jsh.erp.config;

import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.exception.BusinessRunTimeException;
import com.jsh.erp.service.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.handler.HandlerInterceptorAdapter;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.*;

import static com.jsh.erp.service.JobAccess.require;

/** Request attributes are discarded by the servlet container and never shared between users. */
@Configuration
public class JobAccessConfig extends HandlerInterceptorAdapter implements WebMvcConfigurer {
    private final JobAccessService jobs;
    private final JobBillGuard bills;
    private final UserService users;

    public JobAccessConfig(JobAccessService jobs, JobBillGuard bills, UserService users) {
        this.jobs = jobs;
        this.bills = bills;
        this.users = users;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    private static final Set<String> SESSION = new HashSet<>(Arrays.asList(
            "/user/login", "/user/logout", "/user/randomImage", "/user/getUserSession",
            "/user/weixinLogin", "/user/registerUser", "/jobAccess/mine", "/function/findMenuByPNumber"));
    private static final Set<String> SUPPORT = new HashSet<>(Arrays.asList(
            "/msg/readAllMsg", "/msg/batchUpdateStatus",
            "/supplier/findBySelect_cus", "/supplier/findBySelect_sup", "/supplier/findBySelect_organ",
            "/supplier/findBySelect_retail", "/user/updatePwd"));

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod) || "OPTIONS".equals(req.getMethod())) return true;
        String path = (String) req.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (path == null || SESSION.contains(path) || req.getHeader("X-Access-Token") == null) return true;
        try {
            User user = users.getCurrentUser();
            require(user != null && user.getId() != null);
            JobAccess scope = jobs.resolve(user, req.getHeader("X-Job-Id"));
            if (scope == null) return true;
            req.setAttribute(JobAccess.KEY, scope);
            authorize(scope, path, req);
            return true;
        } catch (BusinessRunTimeException denied) {
            if (denied.getCode() != 403) throw denied;
            res.setStatus(403);
            res.setContentType("application/json;charset=UTF-8");
            res.getWriter().write("{\"code\":403,\"message\":\"当前岗位无权限，请核对岗位和数据范围\"}");
            return false;
        }
    }

    public void authorize(JobAccess a, String path, HttpServletRequest req) {
        boolean read = "GET".equals(req.getMethod()) || "HEAD".equals(req.getMethod());
        boolean global = a.enterprise && !a.restrictCreators;
        boolean finance = global && a.rights.contains("FINANCE");
        boolean admin = global && a.rights.contains("ADMIN");
        require(a.rights.contains("VIEW"));
        if (path.toLowerCase(Locale.ROOT).contains("export")) require(a.rights.contains("EXPORT"));
        if (SUPPORT.contains(path)) return;
        if (path.startsWith("/jobAccess/")) {
            require(path.equals("/jobAccess/destinations"));
            return;
        }
        if (path.startsWith("/accountHead/") || path.startsWith("/accountItem/")) {
            require(finance);
            if (!read) require(a.rights.contains(path.endsWith("/batchSetStatus") ? "APPROVE" : "PAY"));
            return;
        }
        if (path.startsWith("/account/") && !path.equals("/account/getAccount") && !path.equals("/account/findBySelect")) {
            require(finance && (read || a.rights.contains("PAY")));
            return;
        }
        if (path.startsWith("/depotHead/") || path.startsWith("/depotItem/") || path.startsWith("/material/")
                || path.startsWith("/depot/")) {
            require(!a.depots.isEmpty() || global);
            for (String key : Arrays.asList("depotId","depotIdF","depotIds")) {
                String[] values = req.getParameterValues(key);
                if (values == null) continue;
                for (String value : values) if (!value.trim().isEmpty()) {
                    for (String id : value.split(",")) require(a.depots.contains(Long.valueOf(id.trim())));
                }
            }
        }
        switch (path) {
            case "/serialNumber/getEnableSerialNumberList":
                require(global); break;
            case "/depot/info":
                require(a.depots.contains(Long.valueOf(req.getParameter("id")))); break;
            case "/depot/findUserDepot":
                require(admin); break;
            case "/depotHead/info": case "/depotHead/delete": case "/depotHead/deleteBatch":
                if (!read) require(a.rights.contains("WRITE"));
                bills.checkIds(req.getParameter(path.endsWith("Batch") ? "ids" : "id"), false);
                break;
            case "/depotItem/getDetailList":
                bills.byId(a, Long.valueOf(req.getParameter("headerId")), false); break;
            case "/depotHead/getBillListByLinkNumber": case "/depotHead/getDetailByNumber":
                bills.byNumber(a, req.getParameter("number")); break;
            case "/depotItem/getBatchNumberList":
                String id = req.getParameter("depotItemId");
                if (id != null && !id.isEmpty() && !"0".equals(id)) bills.item(a, Long.valueOf(id));
                break;
            case "/depotHead/getBuyAndSaleStatistics": case "/depotItem/buyOrSalePrice":
            case "/material/exportExcel": case "/material/getMaterialEnableSerialNumberList":
                require(global); break;
            case "/depotHead/getStatementAccount": case "/depotHead/getNeedCount":
            case "/supplier/getBeginNeedByOrganId":
                require(finance); break;
            case "/depotHead/batchSetLastDebt": case "/depotHead/batchSetLastDeposit":
                require(finance && a.rights.contains("PAY")); break;
            case "/depotHead/batchSetStatus":
                require(a.rights.contains("APPROVE")); break;
            case "/depotHead/batchAddDepotHeadAndDetail":
                require(global && a.rights.contains("WRITE") && a.rights.contains("APPROVE")); break;
            case "/depotHead/forceCloseBatch": case "/depotHead/forceClosePurchaseBatch":
            case "/depotHead/quickEdit": case "/depotHead/addDepotHeadAndDetail":
            case "/depotHead/updateDepotHeadAndDetail": case "/depotItem/importItemExcel":
                require(a.rights.contains("WRITE")); break;
            case "/sequence/buildNumber":
                require(a.rights.contains("WRITE") || a.rights.contains("PAY")); break;
            case "/systemConfig/upload":
                require(a.rights.contains("WRITE") || a.rights.contains("PAY") || admin); break;
            case "/systemConfig/exportExcelByParam":
                require(a.rights.contains("EXPORT")); break;
            case "/log/list": case "/log/info": case "/userBusiness/getBasicData":
                require(admin); break;
            default:
                if (!read) require(admin);
        }
    }
}
