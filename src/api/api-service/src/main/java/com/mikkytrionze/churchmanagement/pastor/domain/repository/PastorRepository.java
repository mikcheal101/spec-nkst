package com.mikkytrionze.churchmanagement.pastor.domain.repository;

import com.mikkytrionze.churchmanagement.pastor.domain.model.Pastor;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface PastorRepository extends JpaRepository<Pastor, Long> {

    @Query("SELECT p.member.id FROM Pastor p WHERE p.member.id IN :memberIds")
    List<Long> findMemberIdsByMemberIdIn(@Param("memberIds") Collection<Long> memberIds);
}
