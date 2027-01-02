package com.ferp.backend.service;

import com.ferp.backend.dto.StudentExaminationResultsResponse;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.ExaminationAttempt;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import com.ferp.backend.repository.StudentRepository;
import com.ferp.backend.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

@Service
@Transactional(readOnly = true)
public class StudentExaminationResultsService {

    private final UserRepository users;
    private final StudentRepository students;
    private final ExaminationAttemptRepository attempts;

    public StudentExaminationResultsService(UserRepository users, StudentRepository students,
            ExaminationAttemptRepository attempts) {
        this.users = users;
        this.students = students;
        this.attempts = attempts;
    }

    public StudentExaminationResultsResponse getOwnResults(String username,
            Integer year, Integer semester) {
        User account = users.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Student account is unavailable"));
        if (account.getRole() != UserRole.STUDENT || !account.isActive()
                || account.isMustChangePassword()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Student access required");
        }
        Student student = students.findByUserAccount_Id(account.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Student academic record is not linked to this account"));
        int duration = student.getDegreeProgramme().getDurationYears();
        if (duration != 3 && duration != 4) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Student degree programme has an invalid duration");
        }
        int maximumYear = duration == 4 || student.isFourthYearDisplayEnabled() ? 4 : 3;
        if (year != null && (year < 1 || year > 4)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Year must be between 1 and 4");
        }
        if (semester != null && (semester < 1 || semester > 2 || year == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Semester must be 1 or 2 and requires a year filter");
        }
        if (year != null && year > maximumYear) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Fourth-year results are not enabled for this student");
        }
        List<Integer> availableYears = IntStream.rangeClosed(1, maximumYear).boxed().toList();
        List<ExaminationAttempt> ownAttempts = attempts.findForStudentResults(student.getId());
        List<StudentExaminationResultsResponse.YearResults> groups = availableYears.stream()
                .filter(candidateYear -> year == null || year.equals(candidateYear))
                .map(candidateYear -> new StudentExaminationResultsResponse.YearResults(candidateYear,
                        IntStream.rangeClosed(1, 2)
                                .filter(candidateSemester -> semester == null || semester == candidateSemester)
                                .mapToObj(candidateSemester -> new StudentExaminationResultsResponse.SemesterResults(
                                        candidateSemester,
                                        ownAttempts.stream()
                                                .filter(attempt -> isInGroup(attempt, candidateYear,
                                                        candidateSemester))
                                                .sorted(Comparator.comparing((ExaminationAttempt attempt) ->
                                                        attempt.getStudentModuleRegistration().getModule()
                                                                .getModuleCode())
                                                        .thenComparing(ExaminationAttempt::getAttemptNumber)
                                                        .thenComparing(attempt -> attempt.getExaminationSession()
                                                                .getExaminationAcademicYear()))
                                                .map(this::toResultRow).toList()))
                                .toList()))
                .toList();
        return new StudentExaminationResultsResponse(availableYears, groups);
    }

    private boolean isInGroup(ExaminationAttempt attempt, int year, int semester) {
        CourseModule module = attempt.getStudentModuleRegistration().getModule();
        return module.getYearOfStudy() == year && module.getSemester() == semester;
    }

    private StudentExaminationResultsResponse.ResultRow toResultRow(ExaminationAttempt attempt) {
        CourseModule module = attempt.getStudentModuleRegistration().getModule();
        Display display = display(attempt);
        return new StudentExaminationResultsResponse.ResultRow(module.getModuleCode(),
                module.getModuleName(), attempt.getAttemptNumber(),
                attemptType(attempt.getAttemptType()),
                attempt.getExaminationSession().getExaminationAcademicYear(),
                display.result(), display.status());
    }

    private Display display(ExaminationAttempt attempt) {
        if (attempt.getWithheldStatus() == ExaminationAttempt.WithheldStatus.UNDER_INVESTIGATION
                || attempt.getWithheldStatus() == ExaminationAttempt.WithheldStatus.PENALTY_CONFIRMED) {
            return new Display("WH", "With-held");
        }
        if (attempt.getAttendanceStatus() == ExaminationAttempt.AttendanceStatus.ABSENT) {
            if (attempt.getMedicalStatus() == ExaminationAttempt.MedicalStatus.APPROVED) {
                return new Display("MED", "Medical approved");
            }
            if (attempt.getMedicalStatus() == ExaminationAttempt.MedicalStatus.REJECTED) {
                return new Display("AB", "Medical rejected");
            }
            return new Display("AB", "Absent");
        }
        String ordinary = attempt.getPublicationStatus() == ExaminationAttempt.PublicationStatus.PUBLISHED
                && attempt.getOfficialGrade() != null ? attempt.getOfficialGrade() : "Pending";
        if (attempt.getWithheldStatus() == ExaminationAttempt.WithheldStatus.CLEARED) {
            return new Display(ordinary, "With held cleared");
        }
        return new Display(ordinary, "");
    }

    private String attemptType(ExaminationAttempt.AttemptType type) {
        return switch (type) {
            case INITIAL -> "Initial";
            case ORDINARY_REPEAT -> "Ordinary Repeat";
            case MEDICAL_FOLLOW_UP -> "Medical Follow-up";
            case WH_REPEAT -> "WH Repeat";
        };
    }

    private record Display(String result, String status) { }
}
