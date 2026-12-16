package com.internhiring.backend.service;

import com.internhiring.backend.dto.RecruiterApplicationRequest;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.RecruiterApplication;
import com.internhiring.backend.entity.RecruiterFormField;
import com.internhiring.backend.entity.RecruiterFormFieldType;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.RecruiterApplicationRepository;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecruiterApplicationServiceTests {

    private final RecruiterApplicationRepository repository = mock(RecruiterApplicationRepository.class);
    private final CompanyRepository companyRepository = mock(CompanyRepository.class);
    private final JobApplicationRepository applicationRepository = mock(JobApplicationRepository.class);
    private final JobRepository jobRepository = mock(JobRepository.class);
    private final NotificationService notificationService = mock(NotificationService.class);
    private final EmailService emailService = mock(EmailService.class);
    private final RecruiterFormFieldService formFieldService = mock(RecruiterFormFieldService.class);
    private final RecruiterApplicationService service = new RecruiterApplicationService(
            repository, companyRepository, null, applicationRepository, jobRepository,
            notificationService, emailService, null, formFieldService);

    @Test
    void cannotListApplicationsOfAnotherRecruitersJob() {
        when(jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(10L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getApplicationsForJob(10L, 2L)).isInstanceOf(RuntimeException.class);
        verify(applicationRepository, never()).findByJobId(any());
    }

    @Test
    void cannotMoveApplicationBackToPending() {
        when(jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(10L, 2L))
                .thenReturn(Optional.of(new Job()));

        assertThatThrownBy(() -> service.updateApplicationStatus(10L, 5L, "PENDING", 2L))
                .isInstanceOf(RuntimeException.class);
        verify(applicationRepository, never()).save(any());
    }

    @Test
    void cannotUpdateApplicationOfAnotherRecruitersJob() {
        when(jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(10L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateApplicationStatus(10L, 5L, "ACCEPTED", 2L))
                .isInstanceOf(RuntimeException.class);
        verify(applicationRepository, never()).findById(any());
        verify(applicationRepository, never()).save(any());
    }

    @Test
    void respectsEmailOptOutAndAvoidsDuplicateEmailOnDecision() {
        Job job = new Job();
        job.setId(10L);
        job.setTitle("Backend Intern");

        User applicant = new User();
        applicant.setId(7L);
        applicant.setEmail("cand@example.com");
        applicant.setFirstName("An");
        applicant.setLastName("Nguyen");
        applicant.setEmailNotificationsEnabled(false);

        JobApplication app = new JobApplication();
        app.setId(5L);
        app.setJob(job);
        app.setApplicant(applicant);
        app.setStatus(JobApplicationStatus.PENDING);

        when(jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(10L, 2L)).thenReturn(Optional.of(job));
        when(applicationRepository.findById(5L)).thenReturn(Optional.of(app));

        service.updateApplicationStatus(10L, 5L, "ACCEPTED", 2L);

        verify(notificationService).sendNotification(eq(applicant), eq(app), anyString(), anyString(), eq("APPLICATION_ACCEPTED"), eq(false));
        verify(emailService, never()).sendEmail(anyString(), anyString(), anyString());
    }

    @Test
    void enforcesDynamicAdminConfiguredFormFieldsOnSubmit() {
        User applicant = new User();
        applicant.setId(3L);
        applicant.setEmail("rec@example.com");

        RecruiterFormField dynamicField = new RecruiterFormField();
        dynamicField.setName("businessLicense");
        dynamicField.setLabel("Business License");
        dynamicField.setRequired(true);
        dynamicField.setValidationRegex("^BL-[0-9]{4}$");
        dynamicField.setType(RecruiterFormFieldType.TEXT);
        dynamicField.setActive(true);

        when(repository.findFirstByApplicantAndStatusOrderByCreatedAtDesc(any(), any())).thenReturn(Optional.empty());
        when(formFieldService.getActiveEntities()).thenReturn(List.of(dynamicField));
        when(companyRepository.existsByTaxCodeIgnoreCaseAndRecruiterIdNot(anyString(), any())).thenReturn(false);
        when(repository.findAll()).thenReturn(List.of());
        when(repository.save(any(RecruiterApplication.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, String> missingDynamic = validBaseFormData();
        assertThatThrownBy(() -> service.submit(applicant, new RecruiterApplicationRequest(missingDynamic)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("businessLicense");

        Map<String, String> invalidDynamic = validBaseFormData();
        invalidDynamic.put("businessLicense", "WRONG");
        assertThatThrownBy(() -> service.submit(applicant, new RecruiterApplicationRequest(invalidDynamic)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("businessLicense");

        Map<String, String> validWithDynamic = validBaseFormData();
        validWithDynamic.put("businessLicense", "BL-2026");
        var response = service.submit(applicant, new RecruiterApplicationRequest(validWithDynamic));
        assertThat(response.formData()).containsEntry("businessLicense", "BL-2026");
    }

    private static Map<String, String> validBaseFormData() {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("logoUrl", "https://example.com/logo.png");
        data.put("coverUrl", "https://example.com/cover.png");
        data.put("companyFullName", "Acme Corp");
        data.put("companyDisplayName", "Acme");
        data.put("taxCode", "0301234567");
        data.put("billingAddress", "123 Le Loi");
        data.put("companySize", "50-100");
        data.put("companyPhone", "0901234567");
        data.put("addresses", "[{\"detail\":\"123 Le Loi\"}]");
        return data;
    }
}
