package com.dormitory.exception;
import com.dormitory.response.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import jakarta.validation.ConstraintViolationException;
@RestControllerAdvice
public class GlobalExceptionHandler {
 private static final Logger log=LoggerFactory.getLogger(GlobalExceptionHandler.class);
 private ResponseEntity<Result<Void>> error(HttpStatus status,String message){return ResponseEntity.status(status).body(Result.failure(status.value(),message));}
 @ExceptionHandler(BusinessException.class)
 public ResponseEntity<Result<Void>> business(BusinessException e){return error(e.getStatus(),e.getMessage());}
 @ExceptionHandler({MethodArgumentNotValidException.class,HandlerMethodValidationException.class,ConstraintViolationException.class,HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class,MissingServletRequestParameterException.class})
 public ResponseEntity<Result<Void>> invalid(Exception e){return error(HttpStatus.BAD_REQUEST,"请求参数错误");}
 @ExceptionHandler(DataAccessException.class)
 public ResponseEntity<Result<Void>> database(DataAccessException e){log.error("Database operation failed: {}",e.getClass().getSimpleName());return error(HttpStatus.INTERNAL_SERVER_ERROR,"数据操作失败");}
 @ExceptionHandler(NoResourceFoundException.class)
 public ResponseEntity<Result<Void>> missing(Exception e){return error(HttpStatus.NOT_FOUND,"资源不存在");}
 @ExceptionHandler(Exception.class)
 public ResponseEntity<Result<Void>> unknown(Exception e){log.error("Request failed: {}",e.getClass().getSimpleName());return error(HttpStatus.INTERNAL_SERVER_ERROR,"系统暂时不可用");}
}