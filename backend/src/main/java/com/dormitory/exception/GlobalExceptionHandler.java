package com.dormitory.exception;
import com.dormitory.response.Result;
import com.dormitory.common.page.PageRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.beans.BeanInstantiationException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.validation.BindException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import jakarta.validation.ConstraintViolationException;
@RestControllerAdvice
public class GlobalExceptionHandler {
 private static final Logger log=LoggerFactory.getLogger(GlobalExceptionHandler.class);
 private ResponseEntity<Result<Void>> error(HttpStatus status,String message){return ResponseEntity.status(status).body(Result.failure(status.value(),message));}
 @ExceptionHandler(BusinessException.class)
 public ResponseEntity<Result<Void>> business(BusinessException e){return error(e.getStatus(),e.getMessage());}
 @ExceptionHandler({BindException.class,HandlerMethodValidationException.class,ConstraintViolationException.class,HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class,MissingServletRequestParameterException.class})
 public ResponseEntity<Result<Void>> invalid(Exception e){return error(HttpStatus.BAD_REQUEST,"请求参数错误");}
 @ExceptionHandler(BeanInstantiationException.class)
 public ResponseEntity<Result<Void>> invalidConstruction(BeanInstantiationException e){
  if(e.getBeanClass()==PageRequest.class && e.getCause() instanceof BusinessException invalid
     && invalid.getStatus()==HttpStatus.BAD_REQUEST) return business(invalid);
  return unknown(e);
 }
 @ExceptionHandler(DataAccessException.class)
 public ResponseEntity<Result<Void>> database(DataAccessException e){
  var conflict=DatabaseConflict.message(e);
  if(conflict.isPresent()) return error(HttpStatus.CONFLICT,conflict.get());
  log.error("Database operation failed: {}",e.getClass().getSimpleName());
  return error(HttpStatus.INTERNAL_SERVER_ERROR,"数据操作失败");
 }
 @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
 public ResponseEntity<Result<Void>> methodNotAllowed(HttpRequestMethodNotSupportedException e){
  return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).headers(e.getHeaders())
    .body(Result.failure(HttpStatus.METHOD_NOT_ALLOWED.value(), "请求方法不受支持"));
 }
 @ExceptionHandler(NoResourceFoundException.class)
 public ResponseEntity<Result<Void>> missing(Exception e){return error(HttpStatus.NOT_FOUND,"资源不存在");}
 @ExceptionHandler(Exception.class)
 public ResponseEntity<Result<Void>> unknown(Exception e){log.error("Request failed: {}",e.getClass().getSimpleName());return error(HttpStatus.INTERNAL_SERVER_ERROR,"系统暂时不可用");}
}
