package com.jsh.erp.controller;

import com.jsh.erp.service.StorePurchaseService;
import com.jsh.erp.utils.BaseResponseInfo;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/storePurchase")
public class StorePurchaseController {
    private final StorePurchaseService service;

    public StorePurchaseController(StorePurchaseService service) {
        this.service = service;
    }

    @GetMapping("/options")
    public BaseResponseInfo options() throws Exception {
        return response(service.options());
    }

    @GetMapping("/receipt")
    public BaseResponseInfo receipt(@RequestParam(value = "id", required = false) Long id,
                                    @RequestParam(value = "number", required = false) String number) throws Exception {
        return response(service.receiptDetail(id, number));
    }

    @GetMapping("/internal")
    public BaseResponseInfo internal(@RequestParam(value = "storeId", required = false) Long storeId,
                                     @RequestParam(value = "beginTime", required = false) String beginTime,
                                     @RequestParam(value = "endTime", required = false) String endTime) throws Exception {
        return response(service.internalLedger(storeId, beginTime, endTime));
    }

    private BaseResponseInfo response(Object data) {
        BaseResponseInfo result = new BaseResponseInfo();
        result.code = 200;
        result.data = data;
        return result;
    }
}
