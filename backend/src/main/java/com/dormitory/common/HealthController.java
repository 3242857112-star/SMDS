package com.dormitory.common;
import com.dormitory.response.Result;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api")
public class HealthController {
 @GetMapping("/health")
 public Result<Map<String,String>> health() { return new Result<>(200,"服务运行正常",Map.of("status","UP")); }
}