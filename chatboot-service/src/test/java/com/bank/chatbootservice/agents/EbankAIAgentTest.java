package com.bank.chatbootservice.agents;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EbankAIAgentTest {

    @Test
    void conversationIdIsScopedToSubjectAndPreservesCallerId() {
        String firstUserConversation = EbankAIAgent.scopedConversationId("user-one", "support");
        String sameUserConversation = EbankAIAgent.scopedConversationId("user-one", "support");
        String otherUserConversation = EbankAIAgent.scopedConversationId("user-two", "support");

        assertThat(firstUserConversation).isEqualTo(sameUserConversation);
        assertThat(firstUserConversation).isNotEqualTo(otherUserConversation);
        assertThat(firstUserConversation).endsWith(":support");
    }

    @Test
    void missingCallerConversationIdUsesUserScopedDefault() {
        assertThat(EbankAIAgent.scopedConversationId("user-one", null))
                .isEqualTo(EbankAIAgent.scopedConversationId("user-one", "default"));
        assertThat(EbankAIAgent.scopedConversationId("user-one", null))
                .isNotEqualTo(EbankAIAgent.scopedConversationId("user-two", null));
    }

    @Test
    void missingSubjectIsRejected() {
        assertThatThrownBy(() -> EbankAIAgent.scopedConversationId(" ", "support"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
