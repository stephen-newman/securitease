package com.example.store.dto;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class CreateOrderRequest {
    private String description;
    private Long customerId;
    private List<Long> productIds;
}
