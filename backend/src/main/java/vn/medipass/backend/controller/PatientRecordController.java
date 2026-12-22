package vn.medipass.backend.controller;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.medipass.backend.api.ApiDtos;
import vn.medipass.backend.security.RequestUser;
import vn.medipass.backend.service.PatientRecordService;

@RestController
@RequestMapping("/api/records")
public class PatientRecordController {
    private final PatientRecordService records;
    private final RequestUser requestUser;

    public PatientRecordController(PatientRecordService records, RequestUser requestUser) {
        this.records = records;
        this.requestUser = requestUser;
    }

    @GetMapping
    public List<ApiDtos.HealthRecordView> mine() {
        return records.mine(requestUser.current());
    }

    @PostMapping
    public ApiDtos.HealthRecordView create(@Valid @RequestBody ApiDtos.CreateHealthRecordRequest request) {
        return records.create(requestUser.current(), request);
    }

    @PutMapping("/{recordId}")
    public ApiDtos.HealthRecordView update(@PathVariable String recordId, @Valid @RequestBody ApiDtos.CreateHealthRecordRequest request) {
        return records.update(requestUser.current(), recordId, request);
    }

    @DeleteMapping("/{recordId}")
    public ResponseEntity<Void> delete(@PathVariable String recordId) {
        records.delete(requestUser.current(), recordId);
        return ResponseEntity.noContent().build();
    }
}
