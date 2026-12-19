package com.mikkytrionze.auth.roles.application.service;

import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.repository.PermissionRepository;
import com.mikkytrionze.auth.roles.domain.service.PermissionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionServiceImpl implements PermissionService {

    private final PermissionRepository permissionRepository;

    @Override
    public Permission saveObject(Permission permission) throws IllegalArgumentException {
        if (Objects.isNull(permission)) {
            throw new IllegalArgumentException("Permission cannot be null!");
        }
        Optional<Permission> fetchedPermission = findExisting(permission);
        if (fetchedPermission.isPresent()) {
            return permissionRepository.save(merge(fetchedPermission.get(), permission));
        }
        log.info("Creating permission: {}", permission.getKey() != null ? permission.getKey() : permission.getName());
        return permissionRepository.saveAndFlush(permission);
    }

    private Optional<Permission> findExisting(Permission permission) {
        Optional<Permission> fetched = Optional.empty();
        if (permission.getKey() != null && !permission.getKey().isBlank()) {
            fetched = permissionRepository.findByKey(permission.getKey());
        }
        if (fetched.isEmpty() && permission.getName() != null) {
            fetched = permissionRepository.findByName(permission.getName());
        }
        if (fetched.isEmpty() && permission.getLegacyAlias() != null) {
            fetched = permissionRepository.findByLegacyAlias(permission.getLegacyAlias());
        }
        return fetched;
    }

    private static Permission merge(Permission existing, Permission incoming) {
        existing.setName(incoming.getName() != null ? incoming.getName() : existing.getName());
        existing.setKey(incoming.getKey() != null ? incoming.getKey() : existing.getKey());
        existing.setResource(incoming.getResource() != null ? incoming.getResource() : existing.getResource());
        existing.setAction(incoming.getAction() != null ? incoming.getAction() : existing.getAction());
        existing.setLegacyAlias(incoming.getLegacyAlias() != null
                ? incoming.getLegacyAlias() : existing.getLegacyAlias());
        existing.setActive(incoming.isActive());
        return existing;
    }

    @Override
    public Optional<Permission> findByName(String name) {
        Optional<Permission> byName = permissionRepository.findByName(name);
        if (byName.isPresent()) return byName;
        Optional<Permission> byAlias = permissionRepository.findByLegacyAlias(name);
        if (byAlias.isPresent()) return byAlias;
        return permissionRepository.findByKey(name);
    }

    @Override
    public Optional<Permission> findByKey(String key) {
        return permissionRepository.findByKey(key);
    }

    @Override
    public Optional<Permission> findByLegacyAlias(String legacyAlias) {
        return permissionRepository.findByLegacyAlias(legacyAlias);
    }

    @Override
    public Optional<Permission> findByCanonical(String resource, String action) {
        return permissionRepository.findByResourceAndAction(resource, action);
    }
}
