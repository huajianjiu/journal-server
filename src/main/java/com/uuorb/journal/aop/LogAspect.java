package com.uuorb.journal.aop;

import cn.hutool.core.date.StopWatch;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONException;
import com.uuorb.journal.mapper.LogMapper;
import com.uuorb.journal.model.LogBean;
import com.uuorb.journal.util.IPUtil;
import com.uuorb.journal.util.TokenUtil;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Date;
import java.util.Objects;

@Aspect
@Component
@Slf4j
public class LogAspect {

    @Resource
    LogMapper logMapper;

    // 令牌自定义标识
    private String header = "Authorization";

    // 定义一个切入点
    @Pointcut("@annotation(com.uuorb.journal.annotation.Log)")
    public void log() {

    }

    @Around("log()")
    public Object log(ProceedingJoinPoint pjp) throws Throwable {
        try {
            //得到request对象
            HttpServletRequest request = ((ServletRequestAttributes)Objects.requireNonNull(RequestContextHolder.getRequestAttributes())).getRequest();
            String requestURI = request.getRequestURI();
            //获取请求参数
            Object[] args = pjp.getArgs();
            String argStr = "";
            try {
                argStr = JSON.toJSONString(args);
            } catch (JSONException e) {
                argStr = "参数转换异常";
            }

            String userID = "";
            if (request.getHeader(header) != null) {
                String token = request.getHeader(header);
                userID = TokenUtil.getUserId(token);
            }

            String ipAddr = IPUtil.getIpAddr(request);
            StopWatch stopWatch = new StopWatch();
            stopWatch.start();
            LogBean logBean = LogBean.builder()
                .url(requestURI)
                .createTime(new Date())
                .functionName(pjp.getSignature().getName())
                .params(argStr)
                .httpMethod(request.getMethod())
                .userID(userID)
                .ip(ipAddr)
                .build();
            Object proceed = pjp.proceed();

            stopWatch.stop();
            long totalTimeMillis = stopWatch.getTotalTimeMillis();
            logBean.setDuration(totalTimeMillis);
            logMapper.insertLog(logBean);
            return proceed;
        } catch (Throwable throwable) {
            // 这里原来又调了一次 pjp.proceed()：目标方法抛异常时会被执行两遍，
            // 记账/删除这类有副作用的接口会重复落库；而且异常被吞掉，
            // GlobalExceptionHandler 根本收不到。改为记日志后原样抛出。
            log.warn("接口执行异常，已原样抛出: {}", throwable.toString());
            throw throwable;
        }
    }
}
