package org.tkit.onecx.ai.provider.rs.external.v1.mappers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.mapstruct.Mapper;
import org.tkit.onecx.ai.provider.domain.daos.AgentMcpToolRuleDAO;
import org.tkit.onecx.ai.provider.domain.daos.GlobalToolDAO;
import org.tkit.onecx.ai.provider.domain.daos.ProviderDAO;
import org.tkit.onecx.ai.provider.domain.daos.ToolDAO;
import org.tkit.onecx.ai.provider.domain.models.AbstractTool;
import org.tkit.onecx.ai.provider.domain.models.Agent;
import org.tkit.onecx.ai.provider.domain.models.AgentGroup;
import org.tkit.onecx.ai.provider.domain.models.AgentMcpToolRule;
import org.tkit.onecx.ai.provider.domain.models.ExternalAgent;
import org.tkit.onecx.ai.provider.domain.models.GlobalScaffold;
import org.tkit.onecx.ai.provider.domain.models.GlobalSkill;
import org.tkit.onecx.ai.provider.domain.models.GlobalTool;
import org.tkit.onecx.ai.provider.domain.models.Model;
import org.tkit.onecx.ai.provider.domain.models.Provider;
import org.tkit.onecx.ai.provider.domain.models.Scaffold;
import org.tkit.onecx.ai.provider.domain.models.Skill;
import org.tkit.onecx.ai.provider.domain.models.Tool;
import org.tkit.onecx.ai.provider.domain.models.enums.ExecutionPolicy;
import org.tkit.onecx.ai.provider.domain.models.enums.ToolPermission;
import org.tkit.quarkus.rs.mappers.OffsetDateTimeMapper;

import gen.org.tkit.onecx.ai.provider.rs.external.v1.model.AgentConfigurationDTOV1;
import gen.org.tkit.onecx.ai.provider.rs.external.v1.model.ChatMessageDTOV1;
import gen.org.tkit.onecx.ai.provider.rs.external.v1.model.ChatRequestDTOV1;
import gen.org.tkit.onecx.ai.provider.rs.external.v1.model.McpServerConfigurationDTOV1;
import gen.org.tkit.onecx.ai.provider.rs.external.v1.model.ModelConfigurationDTOV1;
import gen.org.tkit.onecx.ai.provider.rs.external.v1.model.ProviderConfigurationDTOV1;
import gen.org.tkit.onecx.ai.provider.rs.external.v1.model.ScaffoldConfigurationDTOV1;
import gen.org.tkit.onecx.ai.provider.rs.external.v1.model.SkillConfigurationDTOV1;
import gen.org.tkit.onecx.ai.provider.rs.external.v1.model.ToolRuleConfigurationDTOV1;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.AgentGroupSnapshot;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.AgentSnapshot;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.ChatMessage;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.ChatRequest;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.Conversation;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.ExternalAgentSnapshot;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.ModelSnapshot;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.ProviderSnapshot;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.RequestContext;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.RuntimeChatRequest;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.ScaffoldSnapshot;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.SkillSnapshot;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.ToolRuleSnapshot;
import gen.org.tkit.onecx.ai.provider.runtime.client.model.ToolSnapshot;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Mapper(uses = OffsetDateTimeMapper.class)
public abstract class RuntimeSnapshotMapper {

    @Inject
    AgentMcpToolRuleDAO agentMcpToolRuleDAO;

    @Inject
    ProviderDAO providerDAO;

    @Inject
    ToolDAO toolDAO;

    @Inject
    GlobalToolDAO globalToolDAO;

    /**
     * Builds the runtime request from the active configuration version, the same source the runtime reads through
     * GET /v1/agents/{id}/configuration. Only API keys are read from the live entities, because they are not stored
     * in the configuration version.
     */
    public RuntimeChatRequest toRuntimeRequest(AgentConfigurationDTOV1 configuration,
            ChatRequestDTOV1 chatRequestDTO, List<AgentGroupSnapshot> groups) {
        var request = new RuntimeChatRequest();
        request.setChatRequest(mapChatRequest(chatRequestDTO));
        request.setRootAgent(mapActiveAgent(configuration, groups));
        return request;
    }

    public AgentSnapshot mapActiveAgent(AgentConfigurationDTOV1 configuration, List<AgentGroupSnapshot> groups) {
        var snapshot = new AgentSnapshot();
        if (configuration.getAgent() != null) {
            snapshot.setName(configuration.getAgent().getName());
            snapshot.setDescription(configuration.getAgent().getDescription());
            snapshot.setAdditionalPrompt(configuration.getAgent().getAdditionalPrompt());
            snapshot.setA2aEnabled(configuration.getAgent().getA2aEnabled());
        }
        snapshot.setModel(mapActiveModel(configuration.getModel(), configuration.getProvider()));
        snapshot.setScaffold(mapActiveScaffold(configuration.getScaffold(), configuration.getSkills()));
        snapshot.setTools(mapActiveTools(configuration));
        snapshot.setGroups(groups);
        return snapshot;
    }

    private ModelSnapshot mapActiveModel(ModelConfigurationDTOV1 model, ProviderConfigurationDTOV1 provider) {
        if (model == null) {
            return null;
        }
        var snapshot = new ModelSnapshot();
        snapshot.setName(model.getName());
        snapshot.setModelIdentifier(model.getModelIdentifier());
        snapshot.setModelConfig(model.getModelConfig());
        snapshot.setCommunicationMode(model.getCommunicationMode());
        snapshot.setProvider(mapActiveProvider(provider));
        return snapshot;
    }

    private ProviderSnapshot mapActiveProvider(ProviderConfigurationDTOV1 provider) {
        if (provider == null) {
            return null;
        }
        var live = providerDAO.findById(provider.getId());
        if (live == null) {
            throw missingLiveEntity("Provider", provider.getId());
        }
        var snapshot = new ProviderSnapshot();
        snapshot.setName(provider.getName());
        snapshot.setType(provider.getType());
        snapshot.setDescription(provider.getDescription());
        snapshot.setLlmUrl(provider.getLlmUrl());
        snapshot.setCredentialRef(provider.getCredentialRef());
        snapshot.setAuthMode(provider.getAuthMode());
        return snapshot;
    }

    private ScaffoldSnapshot mapActiveScaffold(ScaffoldConfigurationDTOV1 scaffold,
            List<SkillConfigurationDTOV1> skills) {
        if (scaffold == null) {
            return null;
        }
        var snapshot = new ScaffoldSnapshot();
        snapshot.setName(scaffold.getName());
        snapshot.setSystemPrompt(scaffold.getSystemPrompt());
        snapshot.setSkills(skills == null ? List.of()
                : skills.stream().map(this::mapActiveSkill).toList());
        return snapshot;
    }

    private SkillSnapshot mapActiveSkill(SkillConfigurationDTOV1 skill) {
        var snapshot = new SkillSnapshot();
        snapshot.setName(skill.getName());
        snapshot.setDescription(skill.getDescription());
        snapshot.setInstruction(skill.getInstruction());
        return snapshot;
    }

    private List<ToolSnapshot> mapActiveTools(AgentConfigurationDTOV1 configuration) {
        var servers = new ArrayList<McpServerConfigurationDTOV1>();
        if (configuration.getMcpServers() != null) {
            servers.addAll(configuration.getMcpServers());
        }
        if (configuration.getTools() != null) {
            servers.addAll(configuration.getTools());
        }
        return servers.stream().map(this::mapActiveTool).toList();
    }

    private ToolSnapshot mapActiveTool(McpServerConfigurationDTOV1 server) {
        // The API key is read from the live entity because the configuration does not carry secrets.
        // The type falls back to the live entity for configurations published before the type was stored.
        AbstractTool live = toolDAO.findById(server.getId());
        if (live == null) {
            live = globalToolDAO.findById(server.getId());
        }
        if (live == null) {
            throw missingLiveEntity("Tool", server.getId());
        }
        var snapshot = new ToolSnapshot();
        snapshot.setName(server.getName());
        snapshot.setDescription(server.getDescription());
        snapshot.setUrl(server.getUrl());
        snapshot.setProductName(server.getProductName());
        snapshot.setAppId(server.getAppId());
        var type = server.getType() != null ? server.getType().name() : null;
        if (type == null && live.getType() != null) {
            type = live.getType().name();
        }
        snapshot.setType(type);
        snapshot.setApiKey(live.getApiKey());
        snapshot.setAuthMode(server.getAuthMode());
        snapshot.setExecutionPolicy(mapExecutionPolicy(toExecutionPolicy(server.getUnlistedToolPermission())));
        snapshot.setToolRules(mapActiveRules(server.getToolRules()));
        return snapshot;
    }

    private ExecutionPolicy toExecutionPolicy(McpServerConfigurationDTOV1.UnlistedToolPermissionEnum permission) {
        return permission == null ? null : ExecutionPolicy.fromValueOrDefault(permission.name());
    }

    private List<ToolRuleSnapshot> mapActiveRules(List<ToolRuleConfigurationDTOV1> rules) {
        if (rules == null) {
            return List.of();
        }
        return rules.stream().map(rule -> {
            var snapshot = new ToolRuleSnapshot();
            snapshot.setToolName(rule.getToolName());
            snapshot.setAllowed(mapToolPermission(rule.getPermission() == null ? null
                    : ToolPermission.fromValueOrDefault(rule.getPermission().name())));
            return snapshot;
        }).toList();
    }

    public AgentSnapshot mapAgent(Agent agent) {
        return mapAgent(agent, List.of());
    }

    public AgentSnapshot mapAgent(Agent agent, List<AgentGroupSnapshot> groups) {
        if (agent == null) {
            return null;
        }
        var snapshot = new AgentSnapshot();
        snapshot.setName(agent.getName());
        snapshot.setDescription(agent.getDescription());
        snapshot.setAdditionalPrompt(agent.getAdditionalPrompt());
        snapshot.setA2aEnabled(agent.getA2aEnabled());
        snapshot.setModel(mapModel(agent.getModel()));
        snapshot.setScaffold(agent.getGlobalScaffold() != null ? mapGlobalScaffold(agent.getGlobalScaffold())
                : mapScaffold(agent.getScaffold()));
        snapshot.setTools(mapTools(agent));
        snapshot.setGroups(groups);
        return snapshot;
    }

    public AgentGroupSnapshot mapGroup(AgentGroup group, List<AgentSnapshot> agents,
            List<ExternalAgentSnapshot> externalAgents) {
        if (group == null) {
            return null;
        }
        var snapshot = new AgentGroupSnapshot();
        snapshot.setName(group.getName());
        snapshot.setDescription(group.getDescription());
        snapshot.setRoutingInstructions(group.getRoutingInstructions());
        snapshot.setOrchestrationMode(group.getOrchestrationMode() != null ? group.getOrchestrationMode().name() : null);
        snapshot.setResponseStrategy(group.getResponseStrategy() != null ? group.getResponseStrategy().name() : null);
        snapshot.setAgents(agents != null ? agents : List.of());
        snapshot.setExternalAgents(externalAgents != null ? externalAgents : List.of());
        return snapshot;
    }

    public ExternalAgentSnapshot mapExternalAgent(ExternalAgent agent) {
        if (agent == null) {
            return null;
        }
        var snapshot = new ExternalAgentSnapshot();
        snapshot.setName(agent.getName());
        snapshot.setDescription(agent.getDescription());
        snapshot.setDiscoveryUrl(agent.getDiscoveryUrl());
        snapshot.setApiKey(agent.getApiKey());
        snapshot.setAuthMode(agent.getAuthMode() != null ? agent.getAuthMode().name() : null);
        snapshot.setEnabled(agent.getEnabled());
        return snapshot;
    }

    public ChatMessageDTOV1 mapRuntimeChatMessage(String message, String conversationId) {
        var chatMessage = new ChatMessageDTOV1();
        chatMessage.setMessage(message != null ? message : "");
        chatMessage.setType(ChatMessageDTOV1.TypeEnum.ASSISTANT);
        chatMessage.setConversationId(conversationId);
        chatMessage.setCreationDate(System.currentTimeMillis());
        return chatMessage;
    }

    public ChatRequest mapChatRequest(ChatRequestDTOV1 request) {
        if (request == null) {
            return null;
        }
        var runtimeChatRequest = new ChatRequest();
        runtimeChatRequest.setChatMessage(mapChatMessage(request.getChatMessage()));
        runtimeChatRequest.setRequestContext(mapRequestContext(request));
        runtimeChatRequest.setConversation(mapConversation(request));
        return runtimeChatRequest;
    }

    public RequestContext mapRequestContext(ChatRequestDTOV1 request) {
        if (request.getRequestContext() == null) {
            return null;
        }
        var requestContext = new RequestContext();
        requestContext.setAiContext(request.getRequestContext().getAiContext());
        return requestContext;
    }

    public Conversation mapConversation(ChatRequestDTOV1 request) {
        if (request.getConversation() == null) {
            return null;
        }
        var conversation = new Conversation();
        conversation.setConversationId(request.getConversation().getConversationId());
        conversation.setConversationType(request.getConversation().getConversationType() != null
                ? request.getConversation().getConversationType().value()
                : null);
        conversation.setHistory(request.getConversation().getHistory() != null
                ? request.getConversation().getHistory().stream().map(this::mapChatMessage).toList()
                : List.of());
        return conversation;
    }

    public ChatMessage mapChatMessage(ChatMessageDTOV1 message) {
        if (message == null) {
            return null;
        }
        var runtimeMessage = new ChatMessage();
        runtimeMessage.setConversationId(message.getConversationId());
        runtimeMessage.setMessage(message.getMessage());
        runtimeMessage.setType(message.getType() != null ? message.getType().value() : null);
        runtimeMessage.setCreationDate(message.getCreationDate());
        return runtimeMessage;
    }

    public ModelSnapshot mapModel(Model model) {
        if (model == null) {
            return null;
        }
        var snapshot = new ModelSnapshot();
        snapshot.setName(model.getName());
        snapshot.setModelIdentifier(model.getModelIdentifier());
        snapshot.setModelConfig(model.getModelConfig());
        snapshot.setCommunicationMode(model.getCommunicationMode() != null ? model.getCommunicationMode().name() : null);
        snapshot.setProvider(mapProvider(model.getProvider()));
        return snapshot;
    }

    public ProviderSnapshot mapProvider(Provider provider) {
        if (provider == null) {
            return null;
        }
        var snapshot = new ProviderSnapshot();
        snapshot.setName(provider.getName());
        snapshot.setType(provider.getType() != null ? provider.getType().name() : null);
        snapshot.setDescription(provider.getDescription());
        snapshot.setLlmUrl(provider.getLlmUrl());
        snapshot.setCredentialRef(provider.getId() == null ? null
                : "credential://provider/" + provider.getId() + "/api-key");
        snapshot.setAuthMode(provider.getAuthMode() != null ? provider.getAuthMode().name() : null);
        return snapshot;
    }

    public ScaffoldSnapshot mapScaffold(Scaffold scaffold) {
        if (scaffold == null) {
            return null;
        }
        var skills = new ArrayList<SkillSnapshot>();
        if (scaffold.getSkills() != null) {
            skills.addAll(scaffold.getSkills().stream().map(this::mapSkill).toList());
        }
        if (scaffold.getGlobalSkills() != null) {
            skills.addAll(scaffold.getGlobalSkills().stream().map(this::mapGlobalSkill).toList());
        }
        var snapshot = new ScaffoldSnapshot();
        snapshot.setName(scaffold.getName());
        snapshot.setSystemPrompt(scaffold.getSystemPrompt());
        snapshot.setSkills(skills);
        return snapshot;
    }

    public ScaffoldSnapshot mapGlobalScaffold(GlobalScaffold scaffold) {
        if (scaffold == null) {
            return null;
        }
        var snapshot = new ScaffoldSnapshot();
        snapshot.setName(scaffold.getName());
        snapshot.setSystemPrompt(scaffold.getSystemPrompt());
        snapshot.setSkills(scaffold.getSkills() != null
                ? scaffold.getSkills().stream().map(this::mapGlobalSkill).toList()
                : List.of());
        return snapshot;
    }

    public SkillSnapshot mapSkill(Skill skill) {
        var snapshot = new SkillSnapshot();
        snapshot.setName(skill.getName());
        snapshot.setDescription(skill.getDescription());
        snapshot.setInstruction(skill.getInstruction());
        return snapshot;
    }

    public SkillSnapshot mapGlobalSkill(GlobalSkill skill) {
        var snapshot = new SkillSnapshot();
        snapshot.setName(skill.getName());
        snapshot.setDescription(skill.getDescription());
        snapshot.setInstruction(skill.getInstruction());
        return snapshot;
    }

    public List<ToolSnapshot> mapTools(Agent agent) {
        var tools = new ArrayList<ToolSnapshot>();
        Map<String, List<AgentMcpToolRule>> rulesByToolId = agentRulesByToolId(agent);
        Map<String, List<AgentMcpToolRule>> rulesByGlobalToolId = agentRulesByGlobalToolId(agent);
        if (agent.getTools() != null) {
            tools.addAll(agent.getTools().stream()
                    .map(tool -> mapTool(tool, rulesByToolId.getOrDefault(tool.getId(), List.of())))
                    .toList());
        }
        if (agent.getGlobalTools() != null) {
            tools.addAll(agent.getGlobalTools().stream()
                    .map(tool -> mapGlobalTool(tool, rulesByGlobalToolId.getOrDefault(tool.getId(), List.of())))
                    .toList());
        }
        return tools;
    }

    private Map<String, List<AgentMcpToolRule>> agentRulesByToolId(Agent agent) {
        if (agent.getTools() == null || agent.getTools().isEmpty()) {
            return Map.of();
        }
        var ids = agent.getTools().stream().map(Tool::getId).toList();
        return agentMcpToolRuleDAO.findByAgentAndToolIds(agent.getId(), ids).stream()
                .filter(rule -> rule.getTool() != null)
                .collect(Collectors.groupingBy(rule -> rule.getTool().getId()));
    }

    private Map<String, List<AgentMcpToolRule>> agentRulesByGlobalToolId(Agent agent) {
        if (agent.getGlobalTools() == null || agent.getGlobalTools().isEmpty()) {
            return Map.of();
        }
        var ids = agent.getGlobalTools().stream().map(GlobalTool::getId).toList();
        return agentMcpToolRuleDAO.findByAgentAndGlobalToolIds(agent.getId(), ids).stream()
                .filter(rule -> rule.getGlobalTool() != null)
                .collect(Collectors.groupingBy(rule -> rule.getGlobalTool().getId()));
    }

    public ToolSnapshot mapTool(Tool tool, List<AgentMcpToolRule> rules) {
        var snapshot = buildToolSnapshot(tool, rules);
        snapshot.setProductName(tool.getProductName());
        snapshot.setAppId(tool.getAppId());
        return snapshot;
    }

    public ToolSnapshot mapGlobalTool(GlobalTool tool, List<AgentMcpToolRule> rules) {
        return buildToolSnapshot(tool, rules);
    }

    private ToolSnapshot buildToolSnapshot(AbstractTool tool, List<AgentMcpToolRule> rules) {
        var snapshot = new ToolSnapshot();
        snapshot.setName(tool.getName());
        snapshot.setDescription(tool.getDescription());
        snapshot.setType(tool.getType() != null ? tool.getType().name() : null);
        snapshot.setUrl(tool.getUrl());
        snapshot.setApiKey(tool.getApiKey());
        snapshot.setAuthMode(tool.getAuthMode() != null ? tool.getAuthMode().name() : null);
        snapshot.setExecutionPolicy(mapExecutionPolicy(tool.getExecutionPolicy()));
        snapshot.setToolRules(mapRules(rules));
        return snapshot;
    }

    private List<ToolRuleSnapshot> mapRules(List<AgentMcpToolRule> rules) {
        if (rules == null || rules.isEmpty()) {
            return List.of();
        }
        return rules.stream().map(rule -> {
            var snapshot = new ToolRuleSnapshot();
            snapshot.setToolName(rule.getToolName());
            snapshot.setAllowed(mapToolPermission(rule.getAllowed()));
            return snapshot;
        }).toList();
    }

    private static WebApplicationException missingLiveEntity(String kind, String id) {
        return new WebApplicationException(
                kind + " '" + id + "' from the active configuration no longer exists",
                Response.Status.CONFLICT);
    }

    private ToolSnapshot.ExecutionPolicyEnum mapExecutionPolicy(ExecutionPolicy policy) {
        var canonical = Objects.requireNonNullElse(policy, ExecutionPolicy.DEFAULT).toCanonical();
        if (canonical == ExecutionPolicy.ALWAYS_ALLOW) {
            return ToolSnapshot.ExecutionPolicyEnum.NEVER_ASK;
        }
        return ToolSnapshot.ExecutionPolicyEnum.ALWAYS_ASK;
    }

    private ToolRuleSnapshot.AllowedEnum mapToolPermission(ToolPermission permission) {
        var canonical = Objects.requireNonNullElse(permission, ToolPermission.DEFAULT).toCanonical();
        if (canonical == ToolPermission.ALWAYS_ALLOW) {
            return ToolRuleSnapshot.AllowedEnum.ALLOW;
        }
        if (canonical == ToolPermission.DENY) {
            return ToolRuleSnapshot.AllowedEnum.DENY;
        }
        return ToolRuleSnapshot.AllowedEnum.ALWAYS_ASK;
    }
}
