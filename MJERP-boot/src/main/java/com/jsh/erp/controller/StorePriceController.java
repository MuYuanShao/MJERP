package com.jsh.erp.controller;

import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.exception.BusinessRunTimeException;
import com.jsh.erp.service.StorePriceLabelService;
import com.jsh.erp.utils.BaseResponseInfo;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/storePrice")
public class StorePriceController {
    private final StorePriceLabelService service;

    public StorePriceController(StorePriceLabelService service) {
        this.service = service;
    }

    @GetMapping("/stores")
    public BaseResponseInfo stores() throws Exception {
        return ok(service.previewStores());
    }

    @GetMapping("/list")
    public BaseResponseInfo list(@RequestParam long storeId,
                                 @RequestParam(required = false) Long materialId,
                                 @RequestParam(required = false) String keyword) throws Exception {
        return ok(service.listPrices(storeId, materialId, keyword));
    }

    @PostMapping("/save")
    public BaseResponseInfo save(@RequestBody JSONObject input) throws Exception {
        service.savePrice(input);
        return ok(true);
    }

    @PostMapping("/reset")
    public BaseResponseInfo reset(@RequestBody JSONObject input) throws Exception {
        return ok(service.resetPrice(input));
    }

    @GetMapping("/templates")
    public BaseResponseInfo templates() throws Exception {
        return ok(service.templates());
    }

    @PostMapping("/templates")
    public BaseResponseInfo saveTemplate(@RequestBody JSONObject input) throws Exception {
        return ok(service.saveTemplate(input));
    }

    @GetMapping("/label/preview")
    public BaseResponseInfo preview(@RequestParam(required = false) Long billId,
                                    @RequestParam(required = false) String number,
                                    @RequestParam(required = false) String templateCode) throws Exception {
        return ok(service.previewForCurrentUser(billId, number, templateCode));
    }

    @PostMapping("/label/print")
    public BaseResponseInfo print(@RequestBody JSONObject input) throws Exception {
        return ok(service.print(input));
    }

    @GetMapping("/label/history")
    public BaseResponseInfo history(@RequestParam long billId) throws Exception {
        return ok(service.history(billId));
    }

    @ExceptionHandler(BusinessRunTimeException.class)
    public BaseResponseInfo businessError(BusinessRunTimeException ex) {
        BaseResponseInfo result = new BaseResponseInfo();
        result.code = ex.getCode();
        result.data = ex.getData();
        return result;
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public BaseResponseInfo duplicate() {
        BaseResponseInfo result = new BaseResponseInfo();
        result.code = 409;
        result.data = "门店价格、标签模板或打印记录重复，请刷新后重试";
        return result;
    }

    private BaseResponseInfo ok(Object data) {
        BaseResponseInfo result = new BaseResponseInfo();
        result.code = 200;
        result.data = data;
        return result;
    }
}
