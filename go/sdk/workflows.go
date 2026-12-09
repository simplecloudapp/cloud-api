package simplecloud

import (
	"context"
)

func (c *GroupsClient) ExecuteWorkflow(ctx context.Context, id, workflowID string) (*ModelsExecuteServerGroupWorkflowResponse, error) {
	input := ModelsExecuteManualWorkflowRequest{WorkflowId: &workflowID}
	return execute(c.api.ServerGroupsAPI.ExecuteServerGroupWorkflow(ctx).
		XNetworkID(c.networkID).
		ServerGroupId(id).
		ModelsExecuteManualWorkflowRequest(input).
		Execute())
}

func (c *ServersClient) ExecuteWorkflow(ctx context.Context, id, workflowID string) (*ModelsExecuteServerWorkflowResponse, error) {
	input := ModelsExecuteManualWorkflowRequest{WorkflowId: &workflowID}
	return execute(c.api.ServersAPI.ExecuteServerWorkflow(ctx).
		XNetworkID(c.networkID).
		ServerId(id).
		ModelsExecuteManualWorkflowRequest(input).
		Execute())
}

func (c *PersistentServersClient) ExecuteWorkflow(ctx context.Context, id, workflowID string) (*ModelsExecutePersistentServerWorkflowResponse, error) {
	input := ModelsExecuteManualWorkflowRequest{WorkflowId: &workflowID}
	return execute(c.api.PersistentServersAPI.ExecutePersistentServerWorkflow(ctx).
		XNetworkID(c.networkID).
		PersistentServerId(id).
		ModelsExecuteManualWorkflowRequest(input).
		Execute())
}
