package com.financetracker.data.planning

import com.financetracker.domain.planning.Budget
import com.financetracker.domain.planning.BudgetInput
import com.financetracker.domain.planning.Contribution
import com.financetracker.domain.planning.Goal
import com.financetracker.domain.planning.GoalInput
import com.financetracker.domain.planning.PlanningSnapshot
import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
internal data class WireCategory(val name: String, val direction: String)

@Serializable
internal data class ContributionInput(val amount: String)

/** Shared FastAPI reporting and budget/goal routes. */
internal interface PlanningApi {
    @GET("analytics/dashboard")
    suspend fun dashboard(@Header("Authorization") token: String, @Query("month") month: String): PlanningSnapshot.Dashboard

    @GET("analytics/report")
    suspend fun report(
        @Header("Authorization") token: String, @Query("date_from") start: String?, @Query("date_to") end: String?,
    ): PlanningSnapshot.Report

    @GET("budgets")
    suspend fun budgets(@Header("Authorization") token: String, @Query("month") month: String): List<Budget>

    @GET("categories")
    suspend fun categories(@Header("Authorization") token: String): List<WireCategory>

    @POST("budgets")
    suspend fun createBudget(@Header("Authorization") token: String, @Body input: BudgetInput): Budget

    @PUT("budgets/{id}")
    suspend fun updateBudget(@Header("Authorization") token: String, @Path("id") id: String, @Body input: BudgetInput): Budget

    @DELETE("budgets/{id}")
    suspend fun deleteBudget(@Header("Authorization") token: String, @Path("id") id: String)

    @GET("savings-goals")
    suspend fun goals(@Header("Authorization") token: String): List<Goal>

    @POST("savings-goals")
    suspend fun createGoal(@Header("Authorization") token: String, @Body input: GoalInput): Goal

    @PUT("savings-goals/{id}")
    suspend fun updateGoal(@Header("Authorization") token: String, @Path("id") id: String, @Body input: GoalInput): Goal

    @DELETE("savings-goals/{id}")
    suspend fun deleteGoal(@Header("Authorization") token: String, @Path("id") id: String)

    @GET("savings-goals/{id}/contributions")
    suspend fun history(@Header("Authorization") token: String, @Path("id") id: String): List<Contribution>

    @POST("savings-goals/{id}/contributions")
    suspend fun contribute(
        @Header("Authorization") token: String, @Path("id") id: String,
        @Header("Idempotency-Key") key: String, @Body input: ContributionInput,
    ): Contribution
}
