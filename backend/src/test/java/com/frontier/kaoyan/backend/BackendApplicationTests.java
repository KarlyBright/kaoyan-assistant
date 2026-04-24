package com.frontier.kaoyan.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BackendApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void chatStudyPlanAndCheckInContractsWork() throws Exception {
        MvcResult authResult = mockMvc.perform(post("/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"username":"contract-user","password":"password123","nickname":"Contract User"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.token").isString())
            .andReturn();

        String authorization = "Bearer " + JsonTestUtils.readJsonPath(authResult.getResponse().getContentAsString(), "$.data.token");

        MvcResult sessionResult = mockMvc.perform(post("/chat/sessions")
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"firstQuestion":"How should I plan my CS review?"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.id").isString())
            .andExpect(jsonPath("$.data.createdAt").isNumber())
            .andReturn();

        String sessionId = JsonTestUtils.readJsonPath(sessionResult.getResponse().getContentAsString(), "$.data.id");

        MvcResult streamResult = mockMvc.perform(post("/chat/sessions/{sessionId}/messages/stream", sessionId)
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .content("""
                    {"message":"Please make a study plan"}
                    """))
            .andExpect(status().isOk())
            .andExpect(request().asyncStarted())
            .andReturn();

        mockMvc.perform(asyncDispatch(streamResult))
            .andExpect(status().isOk())
            .andExpect(content().string(org.hamcrest.Matchers.containsString("event:start")))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("event:chunk")))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("event:complete")));

        mockMvc.perform(get("/chat/sessions/{sessionId}/messages", sessionId)
                .header("Authorization", authorization))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data[0].id").isString())
            .andExpect(jsonPath("$.data[0].timestamp").isNumber())
            .andExpect(jsonPath("$.data[1].status").value("completed"));

        MvcResult taskResult = mockMvc.perform(post("/study-plan/tasks")
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"title":"Linear algebra review","completed":false,"date":"2026-04-17","duration":60}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.id").isString())
            .andReturn();

        String taskId = JsonTestUtils.readJsonPath(taskResult.getResponse().getContentAsString(), "$.data.id");

        mockMvc.perform(patch("/study-plan/tasks/{taskId}", taskId)
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"title":"Linear algebra review","completed":true,"date":"2026-04-17","duration":60}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.completed").value(true));

        MvcResult milestoneResult = mockMvc.perform(post("/study-plan/milestones")
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"title":"Phase 1","description":"Finish foundations","deadline":"2026-06-01","progress":20,"subtaskTotal":5,"subtaskDone":1}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.id").isString())
            .andReturn();

        String milestoneId = JsonTestUtils.readJsonPath(milestoneResult.getResponse().getContentAsString(), "$.data.id");

        mockMvc.perform(patch("/study-plan/milestones/{milestoneId}", milestoneId)
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"title":"Phase 1","description":"Finish foundations","deadline":"2026-06-01","progress":40,"subtaskTotal":5,"subtaskDone":2}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.progress").value(40));

        mockMvc.perform(get("/study-plan")
                .header("Authorization", authorization))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.tasks[0].id").isString())
            .andExpect(jsonPath("$.data.milestones[0].id").isString());

        MvcResult phaseResult = mockMvc.perform(post("/study-plan/phases")
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Sprint Stage","startDate":"2026-05-01","endDate":"2026-06-01","goal":"Boost practice speed","completionCriteria":"Complete two mock sets each week","progress":25}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("Sprint Stage"))
            .andReturn();

        String phaseId = JsonTestUtils.readJsonPath(phaseResult.getResponse().getContentAsString(), "$.data.id");

        mockMvc.perform(patch("/study-plan/phases/{phaseId}", phaseId)
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Sprint Stage","startDate":"2026-05-01","endDate":"2026-06-08","goal":"Boost practice speed","completionCriteria":"Complete two mock sets each week","progress":55}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.progress").value(55));

        mockMvc.perform(post("/check-ins")
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"date":"2026-04-17"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.date").value("2026-04-17"))
            .andExpect(jsonPath("$.data.checked").value(true));

        mockMvc.perform(delete("/study-plan/tasks/{taskId}", taskId)
                .header("Authorization", authorization))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data").doesNotExist());

        mockMvc.perform(delete("/study-plan/milestones/{milestoneId}", milestoneId)
                .header("Authorization", authorization))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(delete("/study-plan/phases/{phaseId}", phaseId)
                .header("Authorization", authorization))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(delete("/study-plan/reset")
                .header("Authorization", authorization))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/study-plan")
                .header("Authorization", authorization))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.plan").doesNotExist())
            .andExpect(jsonPath("$.data.tasks").isEmpty())
            .andExpect(jsonPath("$.data.phases").isEmpty())
            .andExpect(jsonPath("$.data.weeklyPlans").isEmpty());
    }
}
