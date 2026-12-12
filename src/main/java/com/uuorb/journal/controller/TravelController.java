package com.uuorb.journal.controller;

import com.uuorb.journal.annotation.Authorization;
import com.uuorb.journal.annotation.UserId;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.TravelVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.service.TravelService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("travel")
public class TravelController {

    private final TravelService service;

    public TravelController(TravelService service) {
        this.service = service;
    }

    @Authorization
    @GetMapping("/list")
    Result<List<TravelVO>> list(@UserId String userId) {
        return Result.ok(service.list(userId));
    }

    @Authorization
    @PostMapping("/save")
    Result<TravelVO> save(
            @UserId String userId,
            @RequestBody(required = false) TravelVO request
    ) throws CustomException {
        if (request == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(service.create(userId, request));
    }

    @Authorization
    @PutMapping("/edit")
    Result<TravelVO> edit(
            @UserId String userId,
            @RequestBody(required = false) TravelVO request
    ) throws CustomException {
        if (request == null || request.getId() == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(service.update(userId, request));
    }

    @Authorization
    @PostMapping("/reorder")
    Result<Void> reorder(
            @UserId String userId,
            @RequestBody(required = false) List<TravelVO> ordered
    ) throws CustomException {
        service.reorder(userId, ordered);
        return Result.ok();
    }

    @Authorization
    @DeleteMapping("/delete/{id}")
    Result<Void> delete(
            @UserId String userId,
            @PathVariable("id") Integer id
    ) throws CustomException {
        if (id == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        service.delete(userId, id);
        return Result.ok();
    }
}
