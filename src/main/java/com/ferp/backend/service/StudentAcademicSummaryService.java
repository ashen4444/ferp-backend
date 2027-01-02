package com.ferp.backend.service;

import com.ferp.backend.dto.StudentAcademicSummaryResponse;
import com.ferp.backend.dto.StudentAcademicSummaryResponse.CreditTotals;
import com.ferp.backend.entity.CourseModule;
import com.ferp.backend.entity.Student;
import com.ferp.backend.entity.StudentModuleRegistration;
import com.ferp.backend.entity.User;
import com.ferp.backend.enums.UserRole;
import com.ferp.backend.repository.ExaminationAttemptRepository;
import com.ferp.backend.repository.StudentModuleRegistrationRepository;
import com.ferp.backend.repository.StudentRepository;
import com.ferp.backend.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

@Service
@Transactional(readOnly = true)
public class StudentAcademicSummaryService {

    private static final CreditTotals ZERO = new CreditTotals(0, 0, 0, 0, 0);

    private final UserRepository users;
    private final StudentRepository students;
    private final StudentModuleRegistrationRepository registrations;
    private final ExaminationAttemptRepository attempts;
    private final StudentResultVisibility visibility;

    public StudentAcademicSummaryService(UserRepository users, StudentRepository students,
            StudentModuleRegistrationRepository registrations, ExaminationAttemptRepository attempts,
            StudentResultVisibility visibility) {
        this.users = users;
        this.students = students;
        this.registrations = registrations;
        this.attempts = attempts;
        this.visibility = visibility;
    }

    public StudentAcademicSummaryResponse getOwnSummary(String username,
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
        validateFilters(year, semester, maximumYear);

        Map<Long, CourseModule> uniqueModules = new HashMap<>();
        for (StudentModuleRegistration registration : registrations.findParticipatingForStudent(
                student.getId(), StudentModuleRegistration.RegistrationStatus.ACTIVE)) {
            CourseModule module = registration.getModule();
            if (module.getYearOfStudy() >= 1 && module.getYearOfStudy() <= maximumYear) {
                uniqueModules.putIfAbsent(module.getModuleId(), module);
            }
        }
        Set<Long> earnedModuleIds = new HashSet<>();
        if (!uniqueModules.isEmpty()) {
            for (var attempt : attempts.findForStudentResults(student.getId())) {
                Long moduleId = attempt.getStudentModuleRegistration().getModule().getModuleId();
                if (uniqueModules.containsKey(moduleId) && visibility.earnsCredits(attempt)) {
                    earnedModuleIds.add(moduleId);
                }
            }
        }
        List<Integer> availableYears = IntStream.rangeClosed(1, maximumYear).boxed().toList();
        List<StudentAcademicSummaryResponse.YearSummary> years = availableYears.stream()
                .filter(candidateYear -> year == null || year.equals(candidateYear))
                .map(candidateYear -> {
                    List<StudentAcademicSummaryResponse.SemesterSummary> semesters =
                            IntStream.rangeClosed(1, 2)
                                    .filter(candidateSemester -> semester == null
                                            || semester == candidateSemester)
                                    .mapToObj(candidateSemester ->
                                            new StudentAcademicSummaryResponse.SemesterSummary(
                                                    candidateSemester,
                                                    totals(uniqueModules.values(), earnedModuleIds,
                                                            candidateYear, candidateSemester)))
                                    .toList();
                    CreditTotals yearTotals = sum(semesters.stream()
                            .map(StudentAcademicSummaryResponse.SemesterSummary::totals).toList());
                    return new StudentAcademicSummaryResponse.YearSummary(candidateYear,
                            yearTotals, semesters);
                })
                .toList();
        CreditTotals overall = sum(years.stream()
                .map(StudentAcademicSummaryResponse.YearSummary::totals).toList());
        StudentAcademicSummaryResponse.Scope scope = semester != null
                ? StudentAcademicSummaryResponse.Scope.SEMESTER
                : year != null ? StudentAcademicSummaryResponse.Scope.YEAR
                    : StudentAcademicSummaryResponse.Scope.OVERALL;
        return new StudentAcademicSummaryResponse(scope, year, semester,
                availableYears, overall, years);
    }

    private CreditTotals totals(Collection<CourseModule> modules, Set<Long> earned,
            int year, int semester) {
        int registeredCredits = 0;
        int earnedCredits = 0;
        int registeredModules = 0;
        int earnedModules = 0;
        for (CourseModule module : modules) {
            if (module.getYearOfStudy() != year || module.getSemester() != semester) continue;
            int credit = module.getCreditValue();
            registeredCredits += credit;
            registeredModules++;
            if (earned.contains(module.getModuleId())) {
                earnedCredits += credit;
                earnedModules++;
            }
        }
        return new CreditTotals(registeredCredits, earnedCredits,
                registeredCredits - earnedCredits, registeredModules, earnedModules);
    }

    private CreditTotals sum(List<CreditTotals> values) {
        if (values.isEmpty()) return ZERO;
        int registered = 0;
        int earned = 0;
        int modules = 0;
        int earnedModules = 0;
        for (CreditTotals value : values) {
            registered += value.registeredCredits();
            earned += value.earnedCredits();
            modules += value.registeredModules();
            earnedModules += value.earnedModules();
        }
        return new CreditTotals(registered, earned, registered - earned, modules, earnedModules);
    }

    private void validateFilters(Integer year, Integer semester, int maximumYear) {
        if (year != null && (year < 1 || year > 4)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Year must be between 1 and 4");
        }
        if (semester != null && (semester < 1 || semester > 2 || year == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Semester must be 1 or 2 and requires a year filter");
        }
        if (year != null && year > maximumYear) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Fourth-year summaries are not enabled for this student");
        }
    }
}
