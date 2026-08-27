package com.scxd.gig.application.request;


import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;


public record Request<T>(
        T body,
        @Min(1) int page,
        @Min(1) int size
) {

    public PageRequest pageRequest() {
        return PageRequest.of(page - 1, size);
    }

}
