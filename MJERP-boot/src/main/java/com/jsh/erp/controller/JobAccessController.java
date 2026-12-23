package com.jsh.erp.controller;

import com.jsh.erp.service.JobAccessService;
import com.jsh.erp.utils.BaseResponseInfo;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/jobAccess")
public class JobAccessController {
    private final JobAccessService jobs;

    public JobAccessController(JobAccessService jobs) {
        this.jobs = jobs;
    }

    @GetMapping("/policy")
    public BaseResponseInfo policy(@RequestParam("userId") Long userId) throws Exception {
        return result(200, jobs.policy(userId));
    }

    @PostMapping("/save")
    public BaseResponseInfo save(@RequestBody JobAccessService.Policy input) throws Exception {
        return result(200, jobs.save(input));
    }

    @GetMapping("/mine")
    public BaseResponseInfo mine() throws Exception {
        return result(200, jobs.mine());
    }

    @GetMapping("/choices")
    public BaseResponseInfo choices() throws Exception {
        return result(200, jobs.choices());
    }

    @GetMapping("/destinations")
    public BaseResponseInfo destinations() {
        return result(200, jobs.destinationOptions());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public BaseResponseInfo conflict(IllegalArgumentException e) {
        return result(409, "授权已变化，请重新加载后再保存");
    }

    private BaseResponseInfo result(int code, Object data) {
        BaseResponseInfo r = new BaseResponseInfo();
        r.code = code;
        r.data = data;
        return r;
    }
}
