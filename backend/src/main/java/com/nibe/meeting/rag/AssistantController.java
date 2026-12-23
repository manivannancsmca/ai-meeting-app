package com.nibe.meeting.rag;

import com.nibe.meeting.common.CurrentUserId;
import com.nibe.meeting.llm.BudgetState;
import com.nibe.meeting.llm.TokenBudget;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/assistant")
public class AssistantController {

    private final AssistantService assistant;
    private final TokenBudget budget;

    public AssistantController(AssistantService assistant, TokenBudget budget) {
        this.assistant = assistant;
        this.budget = budget;
    }

    /** Answers a question from the meetings that the user may read. This can take a minute or longer. */
    @PostMapping("/questions")
    public AssistantAnswer ask(@Valid @RequestBody AssistantQuestion question, @CurrentUserId UUID userId) {
        return assistant.ask(userId, question);
    }

    /** How many tokens the user has used today. Questions and meeting notes share this budget. */
    @GetMapping("/budget")
    public BudgetState budget(@CurrentUserId UUID userId) {
        return budget.stateOf(userId);
    }
}
