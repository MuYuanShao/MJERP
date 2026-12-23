package com.jsh.erp.controller;

import com.jsh.erp.service.StoreDepotService;
import com.jsh.erp.utils.BaseResponseInfo;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/storeDepot")
public class StoreDepotController {
    private final StoreDepotService service;

    public StoreDepotController(StoreDepotService service) {
        this.service = service;
    }

    @GetMapping("/options")
    public BaseResponseInfo options() throws Exception {
        return response(200, service.options());
    }

    @PostMapping("/bind")
    public BaseResponseInfo bind(@RequestBody StoreDepotService.Binding input) throws Exception {
        return response(200, service.bind(input));
    }

    @ExceptionHandler({SecurityException.class, IllegalArgumentException.class, DuplicateKeyException.class})
    public BaseResponseInfo reject(RuntimeException ex) {
        if (ex instanceof DuplicateKeyException) return response(409, "门店编码重复或仓库已有归属，请刷新核对");
        if (ex instanceof SecurityException) return response(403, ex.getMessage());
        return response(400, "门店信息或仓库选择无效，请刷新核对");
    }

    private BaseResponseInfo response(int code, Object data) {
        BaseResponseInfo result = new BaseResponseInfo();
        result.code = code;
        result.data = data;
        return result;
    }
}
