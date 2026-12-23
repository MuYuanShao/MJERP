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

    @PostMapping("/region")
    public BaseResponseInfo region(@RequestBody StoreDepotService.Binding input) throws Exception {
        service.createRegion(input);
        return response(200, true);
    }

    @PostMapping("/move")
    public BaseResponseInfo move(@RequestBody StoreDepotService.Binding input) throws Exception {
        service.moveStore(input);
        return response(200, true);
    }

    @PostMapping("/physical")
    public BaseResponseInfo physical(@RequestBody StoreDepotService.Binding input) throws Exception {
        service.bindHeadOffice(input);
        return response(200, true);
    }

    @PostMapping("/accounting")
    public BaseResponseInfo accounting(@RequestBody StoreDepotService.Binding input) throws Exception {
        service.createAccounting(input);
        return response(200, true);
    }

    @ExceptionHandler({SecurityException.class, IllegalArgumentException.class, DuplicateKeyException.class})
    public BaseResponseInfo reject(RuntimeException ex) {
        if (ex instanceof DuplicateKeyException) return response(409, "编码或仓名重复、仓库已有归属或已设核算总仓，请刷新核对");
        if (ex instanceof SecurityException) return response(403, ex.getMessage());
        return response(400, "区域、门店信息或仓库选择无效，请刷新核对");
    }

    private BaseResponseInfo response(int code, Object data) {
        BaseResponseInfo result = new BaseResponseInfo();
        result.code = code;
        result.data = data;
        return result;
    }
}
