package vn.medipass.backend.repo;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.medipass.backend.domain.Account;
import vn.medipass.backend.domain.Role;

public interface AccountRepository extends JpaRepository<Account, String> {
    Optional<Account> findByEmailIgnoreCase(String email);
    List<Account> findByRoleAndDoctorApprovedFalseOrderByDisplayNameAsc(Role role);
    List<Account> findByRoleOrderByDisplayNameAsc(Role role);
}
