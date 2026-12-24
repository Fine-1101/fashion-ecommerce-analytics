package org.example.fashion.verification;

import java.util.List;
import org.example.fashion.verification.dto.*;
import org.springframework.stereotype.Service;

@Service
public class VerificationReader implements VerificationService {
    private final VerificationServiceImpl operations;

    public VerificationReader(VerificationServiceImpl operations) {
        this.operations = operations;
    }

    @Override
    public List<CaseView> getCases(Long versionId) {
        return operations.getCases(versionId);
    }

    @Override
    public List<ResultView> getResults(Long versionId) {
        return operations.getResults(versionId);
    }
}
