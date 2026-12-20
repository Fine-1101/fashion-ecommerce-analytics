package org.example.fashion.verification;

import org.example.fashion.verification.dto.ResultView;
import org.example.fashion.verification.dto.CaseView;
import java.util.List;

public interface VerificationService {
    List<CaseView> getCases(Long versionId);

    List<ResultView> getResults(Long versionId);
}
