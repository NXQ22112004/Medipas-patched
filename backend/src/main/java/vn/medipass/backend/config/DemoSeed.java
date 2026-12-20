package vn.medipass.backend.config;

import java.util.UUID;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.medipass.backend.domain.Account;
import vn.medipass.backend.domain.HealthRecord;
import vn.medipass.backend.domain.Role;
import vn.medipass.backend.repo.AccountRepository;
import vn.medipass.backend.repo.HealthRecordRepository;
import vn.medipass.backend.service.AuditService;

@Configuration
@Profile("local")
public class DemoSeed {
    @Bean
    ApplicationRunner seedDemoData(
        AccountRepository accounts,
        HealthRecordRepository records,
        PasswordEncoder passwords,
        AuditService audit
    ) {
        return arguments -> {
            Account patient = account(accounts, passwords, "patient-demo", "minh.nguyen.medipass.demo@gmail.com", "Minh Nguyễn", null, Role.PATIENT, false);
            account(accounts, passwords, "doctor-demo", "tran.vanb.medipass.demo@gmail.com", "BS. Trần Văn B", "Phòng khám B", Role.DOCTOR, true);
            account(accounts, passwords, "doctor-pending", "nguyen.hai.an.medipass.demo@gmail.com", "BS. Nguyễn Hải An", "Bệnh viện Thành phố", Role.DOCTOR, false);
            account(accounts, passwords, "admin-demo", "admin.medipass.demo@gmail.com", "Quản trị MediPass", null, Role.ADMIN, false);

            if (records.count() == 0) {
                record(records, patient.id, "Dị ứng", "Thông tin dị ứng", "Penicillin · phản ứng nhẹ");
                record(records, patient.id, "Thuốc đang dùng", "Amlodipine 5 mg", "Uống 1 viên mỗi tối theo chỉ định.");
                record(records, patient.id, "Bệnh nền", "Tăng huyết áp", "Đang theo dõi định kỳ.");
                record(records, patient.id, "Xét nghiệm 3 tháng gần nhất", "Kết quả xét nghiệm", "Các chỉ số minh họa trong giới hạn tham chiếu.");
                record(records, patient.id, "Lần khám gần đây", "Tái khám tim mạch", "Phòng khám Tim mạch An Tâm · 12/12/2026.");
                audit.record("system", patient.id, "DEMO_DATA_SEEDED", "Khởi tạo hồ sơ sức khỏe mẫu");
            }
        };
    }

    private static Account account(
        AccountRepository accounts,
        PasswordEncoder passwords,
        String id,
        String email,
        String name,
        String organization,
        Role role,
        boolean doctorApproved
    ) {
        Account account = accounts.findById(id).orElse(null);
        if (account == null) {
            account = new Account();
            account.id = id;
            account.passwordHash = passwords.encode("demo1234");
            account.displayName = name;
            account.organization = organization;
            account.role = role;
            account.enabled = true;
            account.doctorApproved = doctorApproved;
            account.failedLoginAttempts = 0;
        }
        account.email = email;
        return accounts.save(account);
    }

    private static void record(HealthRecordRepository records, String patientId, String scope, String title, String content) {
        HealthRecord record = new HealthRecord();
        record.id = UUID.randomUUID().toString();
        record.patientId = patientId;
        record.scope = scope;
        record.title = title;
        record.content = content;
        record.recordedAtEpochMs = System.currentTimeMillis();
        records.save(record);
    }
}
