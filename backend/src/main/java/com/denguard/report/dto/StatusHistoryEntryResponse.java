package com.denguard.report.dto;

/**
 * Item do histórico de status, em uma das duas visões: a do autor ({@link StatusHistoryResponse}) ou a do agente
 * ({@link AgentStatusHistoryResponse}, com o responsável).
 */
public sealed interface StatusHistoryEntryResponse permits StatusHistoryResponse, AgentStatusHistoryResponse {
}
