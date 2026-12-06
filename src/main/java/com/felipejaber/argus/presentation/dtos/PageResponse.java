package com.felipejaber.argus.presentation.dtos;

import java.util.List;

import org.springframework.data.domain.Page;

/** Uma página de resultados: os itens, a página atual (começa em 0) e os totais. */
public record PageResponse<T>(List<T> items, int page, int totalPages, long totalItems) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getTotalPages(), page.getTotalElements());
    }
}
