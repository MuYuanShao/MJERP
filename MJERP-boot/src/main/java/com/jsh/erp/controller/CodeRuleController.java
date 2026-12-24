package com.jsh.erp.controller;

import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.service.CodeRuleService;
import com.jsh.erp.service.SkuCatalogService;
import com.jsh.erp.utils.BaseResponseInfo;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/codes")
public class CodeRuleController {
    private final CodeRuleService rules;
    private final SkuCatalogService catalog;
    public CodeRuleController(CodeRuleService rules, SkuCatalogService catalog) {
        this.rules = rules;
        this.catalog = catalog;
    }

    @GetMapping("/rules")
    public BaseResponseInfo rules() throws Exception { return ok(rules.rules()); }

    @PostMapping("/rule")
    public BaseResponseInfo save(@RequestBody CodeRuleService.Rule rule) throws Exception {
        rules.save(rule);
        return ok(true);
    }

    @PostMapping("/allocate")
    public BaseResponseInfo allocate(@RequestBody JSONObject input) throws Exception {
        String kind = input.getString("kind");
        if (!"BARCODE".equals(kind)) rules.tenant(true);
        return ok(rules.allocate(kind,"",input.getIntValue("count")));
    }

    @GetMapping("/objects")
    public BaseResponseInfo objects(@RequestParam String kind) throws Exception { return ok(rules.objects(kind)); }

    @PostMapping("/assign")
    public BaseResponseInfo assign(@RequestBody JSONObject input) throws Exception {
        rules.assign(input.getString("kind"),input.getLong("id"),input.getString("code"));
        return ok(true);
    }

    @GetMapping("/packages")
    public BaseResponseInfo packages(@RequestParam long materialId) throws Exception {
        return ok(catalog.list(materialId));
    }

    @PostMapping("/packages")
    public BaseResponseInfo configure(@RequestBody SkuCatalogService.Settings input) throws Exception {
        catalog.configure(input);
        return ok(true);
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public BaseResponseInfo conflict() {
        BaseResponseInfo result = ok("编码、主条码或辅助条码重复，请检查后重试");
        result.code = 409;
        return result;
    }

    private BaseResponseInfo ok(Object data) {
        BaseResponseInfo result=new BaseResponseInfo();
        result.code=200;
        result.data=data;
        return result;
    }
}
