package com.mikkytrionze.churchmanagement.church.domain.repository;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ChurchRepository extends JpaRepository<Church, Long> {
    Boolean existsByName(String name);

    /**
     * Loads the direct parent eagerly so index hydration never depends on an ambient
     * Hibernate session (scheduled workers and startup reindex have none).
     */
    @EntityGraph(attributePaths = "parentChurch")
    Optional<Church> findWithParentById(Long id);

    /**
     * Serializes church-admin changes for one church. Two concurrent promotions must not both
     * observe "no other admin" and both promote themselves.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Church c WHERE c.id = :id")
    Optional<Church> findByIdForUpdate(@Param("id") Long id);

    /** Batch variant used by search result hydration. */
    @EntityGraph(attributePaths = "parentChurch")
    List<Church> findAllWithParentByIdIn(Collection<Long> ids);

    /** Keyset-paginated projection used by the reindex job. */
    List<Church> findByIdGreaterThanOrderByIdAsc(Long id, Pageable pageable);

    @Query("SELECT c.parentChurch.id FROM Church c WHERE c.id = :id")
    Optional<Long> findParentIdById(@Param("id") Long id);

    @Query("SELECT c.name FROM Church c WHERE c.id = :id")
    Optional<String> findNameById(@Param("id") Long id);

    Page<Church> findByParentChurchId(Long parentChurchId, Pageable pageable);

    Page<Church> findByIdIn(Collection<Long> ids, Pageable pageable);

    @Query("SELECT c.id FROM Church c WHERE c.parentChurch.id IN :parentIds")
    List<Long> findIdsByParentChurchIdIn(@Param("parentIds") Collection<Long> parentIds);

    @Query("""
            SELECT COUNT(c) > 0 FROM Church c
            WHERE ((:parentId IS NULL AND c.parentChurch IS NULL) OR (c.parentChurch.id = :parentId))
              AND LOWER(TRIM(c.name)) = LOWER(TRIM(:name))
              AND c.deleted = false
            """)
    boolean existsDuplicateNameInParent(@Param("parentId") Long parentId, @Param("name") String name);

    @Query("""
            SELECT COUNT(c) > 0 FROM Church c
            WHERE ((:parentId IS NULL AND c.parentChurch IS NULL) OR (c.parentChurch.id = :parentId))
              AND LOWER(TRIM(c.name)) = LOWER(TRIM(:name))
              AND c.deleted = false
              AND c.id <> :id
            """)
    boolean existsDuplicateNameInParentExcludingId(@Param("parentId") Long parentId, @Param("name") String name, @Param("id") Long id);

    @Query("""
            SELECT c FROM Church c
            LEFT JOIN c.parentChurch p
            WHERE c.deleted = false
              AND (LOWER(c.name) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(c.address) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(p.name) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(c.emailAddress) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<Church> searchAll(@Param("query") String query, Pageable pageable);

    @Query("""
            SELECT c FROM Church c
            LEFT JOIN c.parentChurch p
            WHERE c.id IN :ids
              AND c.deleted = false
              AND (LOWER(c.name) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(c.address) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(p.name) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(c.emailAddress) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<Church> searchByIdIn(@Param("ids") Collection<Long> ids,
                              @Param("query") String query,
                              Pageable pageable);

    long countByIdInAndDeletedFalse(Collection<Long> ids);

    long countByDeletedFalse();
}
