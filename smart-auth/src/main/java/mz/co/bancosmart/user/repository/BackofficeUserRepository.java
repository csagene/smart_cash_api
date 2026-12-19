package mz.co.bancosmart.user.repository;

import mz.co.bancosmart.user.domain.BackofficeUserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BackofficeUserRepository extends JpaRepository<BackofficeUserEntity, Long> {
    Optional<BackofficeUserEntity> findByUsernameIgnoreCase(String username);
    Optional<BackofficeUserEntity> findByEmailIgnoreCase(String email);
    List<BackofficeUserEntity> findAllByOrderByIdAsc();
}
