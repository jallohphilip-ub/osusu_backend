package com.creditsociety.service;

import com.creditsociety.model.Loan;
import com.creditsociety.model.Member;
import com.creditsociety.repository.LoanRepository;
import com.creditsociety.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class LoanService {
    
    private final LoanRepository loanRepository;
    private final MemberRepository memberRepository;
    
    public List<Loan> getAllLoans() {
        log.debug("Fetching all loans");
        return loanRepository.findAllWithMembers();
    }
    
    public Optional<Loan> getLoanById(Long id) {
        log.debug("Fetching loan with id: {}", id);
        return loanRepository.findByIdWithMember(id);
    }
    
    public Optional<Loan> getLoanByLoanNumber(String loanNumber) {
        log.debug("Fetching loan with loan number: {}", loanNumber);
        return loanRepository.findByLoanNumber(loanNumber);
    }
    
    public List<Loan> getLoansByMemberId(Long memberId) {
        log.debug("Fetching loans for member id: {}", memberId);
        return loanRepository.findByMemberIdWithMember(memberId);
    }
    
    public List<Loan> getLoansByType(Loan.LoanType loanType) {
        log.debug("Fetching loans by type: {}", loanType);
        return loanRepository.findByLoanType(loanType);
    }
    
    public List<Loan> getLoansByStatus(Loan.LoanStatus loanStatus) {
        log.debug("Fetching loans by status: {}", loanStatus);
        return loanRepository.findByLoanStatus(loanStatus);
    }
    
    public Loan createLoan(Loan loan) {
        log.debug("Creating new loan for member id: {}", loan.getMember().getId());
        
        // Validate member exists
        Member member = memberRepository.findById(loan.getMember().getId())
                .orElseThrow(() -> new IllegalArgumentException("Member not found with id: " + loan.getMember().getId()));
        
        // Generate loan number if not provided
        if (loan.getLoanNumber() == null || loan.getLoanNumber().isEmpty()) {
            loan.setLoanNumber(generateLoanNumber(loan.getLoanType()));
        } else {
            // If loan number is provided, check if it already exists
            if (loanRepository.existsByLoanNumber(loan.getLoanNumber())) {
                throw new IllegalArgumentException("Loan with loan number already exists: " + loan.getLoanNumber());
            }
        }
        
        // Calculate monthly payment using EMI formula
        BigDecimal monthlyPayment = calculateMonthlyPayment(
            loan.getPrincipalAmount(), 
            loan.getInterestRate(), 
            loan.getLoanTermMonths()
        );
        
        loan.setMember(member);
        loan.setMonthlyPayment(monthlyPayment);
        loan.setOutstandingBalance(loan.getPrincipalAmount());
        
        if (loan.getEndDate() == null) {
            loan.setEndDate(loan.getStartDate().plusMonths(loan.getLoanTermMonths()));
        }
        
        return loanRepository.save(loan);
    }
    
    public Loan updateLoan(Long id, Loan loanDetails) {
        log.debug("Updating loan with id: {}", id);
        
        Loan loan = loanRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Loan not found with id: " + id));
        
        // Update fields (don't update loanNumber as it's auto-generated and shouldn't change)
        loan.setLoanType(loanDetails.getLoanType());
        loan.setPrincipalAmount(loanDetails.getPrincipalAmount());
        loan.setInterestRate(loanDetails.getInterestRate());
        loan.setLoanTermMonths(loanDetails.getLoanTermMonths());
        loan.setStartDate(loanDetails.getStartDate());
        loan.setLoanStatus(loanDetails.getLoanStatus());
        loan.setPurpose(loanDetails.getPurpose());
        
        // Update member if provided
        if (loanDetails.getMember() != null && loanDetails.getMember().getId() != null) {
            Member member = memberRepository.findById(loanDetails.getMember().getId())
                    .orElseThrow(() -> new IllegalArgumentException("Member not found with id: " + loanDetails.getMember().getId()));
            loan.setMember(member);
        }
        
        // Recalculate monthly payment and end date if loan terms changed
        BigDecimal monthlyPayment = calculateMonthlyPayment(
            loan.getPrincipalAmount(), 
            loan.getInterestRate(), 
            loan.getLoanTermMonths()
        );
        loan.setMonthlyPayment(monthlyPayment);
        loan.setEndDate(loan.getStartDate().plusMonths(loan.getLoanTermMonths()));
        
        return loanRepository.save(loan);
    }
    
    public void deleteLoan(Long id) {
        log.debug("Deleting loan with id: {}", id);
        
        if (!loanRepository.existsById(id)) {
            throw new IllegalArgumentException("Loan not found with id: " + id);
        }
        
        loanRepository.deleteById(id);
    }
    
    public Loan approveLoan(Long loanId) {
        log.debug("Approving loan with id: {}", loanId);
        
        Loan loan = loanRepository.findById(loanId)
                .orElseThrow(() -> new IllegalArgumentException("Loan not found with id: " + loanId));
        
        loan.setLoanStatus(Loan.LoanStatus.APPROVED);
        return loanRepository.save(loan);
    }
    
    public Loan activateLoan(Long loanId) {
        log.debug("Activating loan with id: {}", loanId);
        
        Loan loan = loanRepository.findById(loanId)
                .orElseThrow(() -> new IllegalArgumentException("Loan not found with id: " + loanId));
        
        if (loan.getLoanStatus() != Loan.LoanStatus.APPROVED) {
            throw new IllegalStateException("Loan must be approved before activation");
        }
        
        loan.setLoanStatus(Loan.LoanStatus.ACTIVE);
        return loanRepository.save(loan);
    }
    
    public List<Loan> getOverdueLoans() {
        return loanRepository.findOverdueLoans(LocalDate.now());
    }
    
    public BigDecimal getTotalOutstandingBalanceByMemberId(Long memberId) {
        BigDecimal total = loanRepository.getTotalOutstandingBalanceByMemberId(memberId);
        return total != null ? total : BigDecimal.ZERO;
    }
    
    public String generateLoanNumber(Loan.LoanType loanType) {
        String prefix = switch (loanType) {
            case PERSONAL -> "PL";
            case HOME -> "HL";
            case VEHICLE -> "VL";
            case EDUCATION -> "EL";
            case BUSINESS -> "BL";
            case GOLD -> "GL";
            case AGRICULTURE -> "AL";
        };
        
        String timestamp = String.valueOf(System.currentTimeMillis());
        return prefix + timestamp.substring(timestamp.length() - 10);
    }
    
    public void makeLoanPayment(Long loanId, BigDecimal amount, String description) {
        log.debug("Processing loan payment for loan id: {} amount: {}", loanId, amount);
        
        Loan loan = loanRepository.findById(loanId)
                .orElseThrow(() -> new IllegalArgumentException("Loan not found with id: " + loanId));
        
        if (loan.getLoanStatus() != Loan.LoanStatus.ACTIVE) {
            throw new IllegalStateException("Can only make payments on active loans");
        }
        
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Payment amount must be greater than zero");
        }
        
        if (amount.compareTo(loan.getOutstandingBalance()) > 0) {
            throw new IllegalArgumentException("Payment amount cannot exceed outstanding balance");
        }
        
        // Update outstanding balance
        BigDecimal newBalance = loan.getOutstandingBalance().subtract(amount);
        loan.setOutstandingBalance(newBalance);
        
        // If loan is fully paid, mark as completed
        if (newBalance.compareTo(BigDecimal.ZERO) == 0) {
            loan.setLoanStatus(Loan.LoanStatus.COMPLETED);
        }
        
        loanRepository.save(loan);
        log.info("Loan payment processed successfully. New outstanding balance: {}", newBalance);
    }
    
    private BigDecimal calculateMonthlyPayment(BigDecimal principal, BigDecimal annualRate, Integer termMonths) {
        if (annualRate.compareTo(BigDecimal.ZERO) == 0) {
            return principal.divide(BigDecimal.valueOf(termMonths), 2, RoundingMode.HALF_UP);
        }
        
        BigDecimal monthlyRate = annualRate.divide(BigDecimal.valueOf(1200), 10, RoundingMode.HALF_UP);
        BigDecimal onePlusRate = BigDecimal.ONE.add(monthlyRate);
        BigDecimal power = onePlusRate.pow(termMonths);
        
        BigDecimal numerator = principal.multiply(monthlyRate).multiply(power);
        BigDecimal denominator = power.subtract(BigDecimal.ONE);
        
        return numerator.divide(denominator, 2, RoundingMode.HALF_UP);
    }
}