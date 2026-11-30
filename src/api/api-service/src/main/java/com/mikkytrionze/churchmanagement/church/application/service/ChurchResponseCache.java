package com.mikkytrionze.churchmanagement.church.application.service;

import com.mikkytrionze.churchmanagement.church.application.mapper.ChurchMapper;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

/**
 * Caches only the unauthenticated church projection. Authorization is checked by
 * the caller before this cache is consulted, so a cache hit cannot bypass scope.
 */
@Component
@RequiredArgsConstructor
public class ChurchResponseCache {

    private final ChurchRepository churchRepository;

    @Cacheable(value = "churches", key = "#id")
    public ChurchResponse load(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("Church Id is required!");
        }
        Church church = churchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(Church.class.getName(), id));
        return ChurchMapper.toResponse(church);
    }
}
