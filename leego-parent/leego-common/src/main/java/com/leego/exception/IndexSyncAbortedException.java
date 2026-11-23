package com.leego.exception;

/** 全量同步超时或中断；此时不要释放锁，等 TTL 过期。 */
public class IndexSyncAbortedException extends RuntimeException {

    public IndexSyncAbortedException(String message) {
        super(message);
    }

    public IndexSyncAbortedException(String message, Throwable cause) {
        super(message, cause);
    }
}
