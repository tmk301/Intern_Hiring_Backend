package com.internhiring.backend.service;

import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.util.Translator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
@Slf4j
public class SlaMonitorSchedulerService {

    private static final List<JobApplicationStatus> ACTIVE_SLA_STATUSES = List.of(
            JobApplicationStatus.PENDING,
            JobApplicationStatus.BLIND_REVIEW
    );
    private static final DateTimeFormatter DEADLINE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final JobApplicationRepository applicationRepository;
    private final SlaMetricsService slaMetricsService;
    private final NotificationService notificationService;
    private final MicroTaskService microTaskService;

    @Value("${sla.reminder-hours:24}")
    private long reminderHours = 24;

    @Value("${sla.grace-days:7}")
    private long graceDays = 7;

    @Autowired
    public SlaMonitorSchedulerService(
            JobApplicationRepository applicationRepository,
            SlaMetricsService slaMetricsService,
            NotificationService notificationService,
            MicroTaskService microTaskService) {
        this.applicationRepository = applicationRepository;
        this.slaMetricsService = slaMetricsService;
        this.notificationService = notificationService;
        this.microTaskService = microTaskService;
    }

    public SlaMonitorSchedulerService(
            JobApplicationRepository applicationRepository,
            SlaMetricsService slaMetricsService,
            NotificationService notificationService) {
        this(applicationRepository, slaMetricsService, notificationService, null);
    }

    public SlaMonitorSchedulerService(
            JobApplicationRepository applicationRepository,
            SlaMetricsService slaMetricsService,
            NotificationService notificationService,
            long reminderHours,
            long graceDays) {
        this(applicationRepository, slaMetricsService, notificationService, reminderHours, graceDays, null);
    }

    public SlaMonitorSchedulerService(
            JobApplicationRepository applicationRepository,
            SlaMetricsService slaMetricsService,
            NotificationService notificationService,
            long reminderHours,
            long graceDays,
            MicroTaskService microTaskService) {
        this.applicationRepository = applicationRepository;
        this.slaMetricsService = slaMetricsService;
        this.notificationService = notificationService;
        this.reminderHours = reminderHours;
        this.graceDays = graceDays;
        this.microTaskService = microTaskService;
    }

    @Scheduled(
            fixedRateString = "${sla.monitor.fixed-rate-ms:900000}",
            initialDelayString = "${sla.monitor.initial-delay-ms:60000}"
    )
    @Transactional
    public void monitorSla() {
        runSlaMonitor(LocalDateTime.now());
    }

    @Transactional
    public void runSlaMonitor(LocalDateTime now) {
        cleanupAbandonedMicroTaskSessions(now);
        sendSlaReminders(now);
        markOverdueApplications(now);
        expireOverdueApplications(now);
    }

    @Transactional
    public void cleanupAbandonedMicroTaskSessions(LocalDateTime now) {
        if (microTaskService != null) {
            microTaskService.finalizeAbandonedSessions(now);
        }
    }

    @Transactional
    public void sendSlaReminders(LocalDateTime now) {
        LocalDateTime reminderCutoff = now.plusHours(reminderHours);
        List<JobApplication> applications = applicationRepository.findApplicationsNeedingSlaReminder(
                ACTIVE_SLA_STATUSES,
                now,
                reminderCutoff
        );
        if (applications.isEmpty()) {
            return;
        }

        log.info("Sending SLA deadline reminders for {} applications", applications.size());
        for (JobApplication app : applications) {
            app.setSlaReminderSent(true);
            applicationRepository.save(app);

            Job job = app.getJob();
            User recruiter = job != null ? job.getRecruiter() : null;
            if (recruiter == null) {
                continue;
            }

            String jobTitle = job.getTitle() != null ? job.getTitle() : "";
            String formattedDeadline = app.getSlaDeadlineAt() != null
                    ? app.getSlaDeadlineAt().format(DEADLINE_FORMATTER)
                    : "";

            // Zero-Leak: never include candidate identity/contact/CV in recruiter SLA reminders.
            notificationService.sendNotification(
                    recruiter,
                    app,
                    Translator.toLocale("notification.sla.reminder.title"),
                    Translator.toLocale("notification.sla.reminder.desc", new Object[]{jobTitle, formattedDeadline}),
                    "SLA_REMINDER_24H",
                    true
            );
        }
    }

    @Transactional
    public void markOverdueApplications(LocalDateTime now) {
        List<JobApplication> applications = applicationRepository.findApplicationsPastSlaDeadline(
                ACTIVE_SLA_STATUSES,
                now
        );
        if (applications.isEmpty()) {
            return;
        }

        log.info("Marking {} applications as OVERDUE", applications.size());
        for (JobApplication app : applications) {
            app.setStatus(JobApplicationStatus.OVERDUE);
            app.setSlaOverdueAt(now);
            app.setSlaMet(false);
            applicationRepository.save(app);

            Job job = app.getJob();
            User recruiter = job != null ? job.getRecruiter() : null;
            if (recruiter == null) {
                continue;
            }

            boolean newlyBlocked = slaMetricsService.recordOverdueTransition(recruiter.getId());
            String jobTitle = job.getTitle() != null ? job.getTitle() : "";

            // Zero-Leak: never include candidate identity/contact/CV in recruiter overdue notices.
            notificationService.sendNotification(
                    recruiter,
                    app,
                    Translator.toLocale("notification.sla.overdue.title"),
                    Translator.toLocale("notification.sla.overdue.desc", new Object[]{jobTitle}),
                    "SLA_OVERDUE",
                    true
            );

            if (newlyBlocked) {
                int threshold = slaMetricsService.getBlockThreshold();
                if (threshold <= 0) {
                    threshold = SiteConfigService.DEFAULT_SLA_BLOCK_THRESHOLD;
                }
                long overdueCount = applicationRepository.countByJobRecruiterIdAndStatus(
                        recruiter.getId(),
                        JobApplicationStatus.OVERDUE
                );
                long displayOverdueCount = Math.max(overdueCount, threshold);

                notificationService.sendNotification(
                        recruiter,
                        app,
                        Translator.toLocale("notification.sla.posting_blocked.title"),
                        Translator.toLocale("notification.sla.posting_blocked.desc",
                                new Object[]{displayOverdueCount, threshold}),
                        "SLA_POSTING_BLOCKED",
                        true
                );
            }
        }
    }

    @Transactional
    public void expireOverdueApplications(LocalDateTime now) {
        LocalDateTime graceCutoff = now.minusDays(graceDays);
        List<JobApplication> applications = applicationRepository.findOverdueApplicationsPastGrace(
                JobApplicationStatus.OVERDUE,
                graceCutoff
        );
        if (applications.isEmpty()) {
            return;
        }

        log.info("Expiring {} overdue applications past grace period", applications.size());
        for (JobApplication app : applications) {
            app.setStatus(JobApplicationStatus.EXPIRED_NO_RESPONSE);
            applicationRepository.save(app);

            Job job = app.getJob();
            User recruiter = job != null ? job.getRecruiter() : null;
            if (recruiter != null && recruiter.getId() != null) {
                slaMetricsService.recordOverdueGraceExpired(recruiter.getId());
            }

            User applicant = app.getApplicant();
            if (applicant != null) {
                String jobTitle = job != null && job.getTitle() != null ? job.getTitle() : "";
                notificationService.sendNotification(
                        applicant,
                        app,
                        Translator.toLocale("notification.sla.expired_no_response.title"),
                        Translator.toLocale("notification.sla.expired_no_response.desc", new Object[]{jobTitle}),
                        "APPLICATION_EXPIRED_NO_RESPONSE",
                        true
                );
            }
        }
    }
}
