package com.youpass.backend.exception.system;

public class TaskRejectException extends RuntimeException {
  public TaskRejectException(String message) {
    super(message);
  }
}
