package com.loglens;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.controller.DashboardController;
import com.loglens.dto.*;
import com.loglens.dto.DashboardResponse.*;
import com.loglens.exception.GlobalExceptionHandler;
import com.loglens.service.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Standalone MockMvc: no JPA/Spring Boot context. */
class DashboardControllerTest {
    private final DashboardService service=mock(DashboardService.class);private MockMvc mvc;
    @BeforeEach void setup(){mvc=MockMvcBuilders.standaloneSetup(new DashboardController(service,new IngestAuthorizer("fixture-service-key"))).setControllerAdvice(new GlobalExceptionHandler()).setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper())).build();DashboardSummary summary=new DashboardSummary(4,3,2,1,1,1,1,0,1,1);DashboardResponse response=new DashboardResponse(summary,Collections.singletonList(new TimeBucket("14/12 10:00",4)),Collections.singletonList(new ProjectBucket("HRM",4)),Collections.singletonList(new PriorityError("25","HRM","PRODUCTION","Không lưu được hồ sơ","CRITICAL","NEW",1000L,null,"com.hrm.Employee","save","Employee.java",128L)),1000,2000,3000,"Asia/Ho_Chi_Minh","HOUR");when(service.get(any(),any(),any(),any())).thenReturn(response);}
    @Test void mobileContractIncludesMetricsChartsAndNavigableErrorId()throws Exception{String result=mvc.perform(get("/dashboard").header("Authorization","Bearer fixture-service-key").param("project","HRM").param("environment","PRODUCTION").param("from","1000").param("to","2000")).andExpect(status().isOk()).andExpect(jsonPath("$.summary.totalErrors").value(4)).andExpect(jsonPath("$.summary.newErrors").value(2)).andExpect(jsonPath("$.summary.inProgressErrors").value(1)).andExpect(jsonPath("$.summary.resolvedErrors").value(1)).andExpect(jsonPath("$.summary.criticalErrors").value(1)).andExpect(jsonPath("$.summary.unclassifiedErrors").value(1)).andExpect(jsonPath("$.trend[0].count").value(4)).andExpect(jsonPath("$.byProject[0].project").value("HRM")).andExpect(jsonPath("$.priority[0].id").value("25")).andReturn().getResponse().getContentAsString();verify(service).get("HRM","PRODUCTION",1000L,2000L);assertThat(result).doesNotContain("duplicateEvents");if(Boolean.getBoolean("loglens.test.exportDashboard"))java.nio.file.Files.write(java.nio.file.Paths.get("target/dashboard-mobile-response.json"),result.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    @Test void emptyDashboardKeepsRequiredZerosAndArraysEvenWithNonDefaultSerialization()throws Exception{
        ObjectMapper compact=new ObjectMapper().setSerializationInclusion(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT);
        DashboardResponse empty=new DashboardResponse(new DashboardSummary(0,0,0,0,0,0,0,0,0,0),Collections.singletonList(new TimeBucket("14/12",0)),Collections.emptyList(),Collections.emptyList(),1000,2000,3000,"Asia/Ho_Chi_Minh","HOUR");
        String json=compact.writeValueAsString(empty);com.fasterxml.jackson.databind.JsonNode body=compact.readTree(json);
        assertThat(body.path("summary").has("totalErrors")).isTrue();assertThat(body.path("summary").has("unclassifiedErrors")).isTrue();
        assertThat(body.path("priority").isArray()).isTrue();assertThat(body.path("byProject").isArray()).isTrue();assertThat(body.path("trend").get(0).has("count")).isTrue();
        if(Boolean.getBoolean("loglens.test.exportDashboard"))java.nio.file.Files.write(java.nio.file.Paths.get("target/dashboard-mobile-empty.json"),json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    @Test void missingDatesUseServiceDefaults()throws Exception{mvc.perform(get("/dashboard").header("X-LogLens-Key","fixture-service-key")).andExpect(status().isOk());verify(service).get(null,null,null,null);}
    @Test void unauthorizedRequestNeverReadsData()throws Exception{mvc.perform(get("/dashboard").header("Authorization","Bearer incorrect-fixture-key")).andExpect(status().isUnauthorized());verifyNoInteractions(service);}
    @Test void invalidTimeParameterDoesNotQuery()throws Exception{mvc.perform(get("/dashboard").header("Authorization","Bearer fixture-service-key").param("from","not-a-number")).andExpect(status().isBadRequest());verifyNoInteractions(service);}
    @Test void readFailureDoesNotReturnFakeZerosOrSqlDetails()throws Exception{doThrow(new DataRetrievalFailureException("private SQL failure details")).when(service).get(any(),any(),any(),any());String result=mvc.perform(get("/dashboard").header("Authorization","Bearer fixture-service-key")).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("READ_UNAVAILABLE")).andReturn().getResponse().getContentAsString();assertThat(result).doesNotContain("private SQL failure details","totalErrors");}
}
