package io.huahill.flowkit.views;

import io.huahill.flowkit.contracts.error.BusinessFailure;
import io.huahill.flowkit.contracts.error.ErrorCode;
import java.util.Objects;
import java.util.function.Consumer;

final class ViewBusinessFailureHandler {
    private ViewBusinessFailureHandler() {
    }

    static void handle(BusinessFailure failure, Consumer<BusinessFailure> validationHandler) {
        if (failure.errorCode() != ErrorCode.VALIDATION_FAILED) {
            throw failure;
        }
        Objects.requireNonNull(validationHandler).accept(failure);
    }
}
