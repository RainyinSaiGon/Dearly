package medication

import (
	"context"
	"errors"
	"net/http"

	"github.com/dearly/backend/internal/auth"
	"github.com/dearly/backend/internal/pin"
	"github.com/gin-gonic/gin"
)

const markTakenIntent = "MARK_TAKEN"

type elderResolver interface {
	Resolve(c *gin.Context, requested string) (string, error)
}

type Handler struct {
	service  *Service
	resolver elderResolver
	grants   verificationGrantConsumer
	pins     pinVerifier
}

type verificationGrantConsumer interface {
	ConsumeVerificationGrant(ctx context.Context, userID, intent, grant string) error
}

type pinVerifier interface {
	Verify(ctx context.Context, userID, pin string) error
}

func NewHandler(
	service *Service, resolver elderResolver, grants verificationGrantConsumer, pins pinVerifier,
) *Handler {
	return &Handler{service: service, resolver: resolver, grants: grants, pins: pins}
}

func (h *Handler) RegisterRoutes(rg *gin.RouterGroup) {
	rg.GET("", h.List)
	rg.POST("", h.Create)
	rg.PUT("/:id", h.Update)
	rg.DELETE("/:id", h.Delete)
	rg.POST("/:id/taken", h.MarkTaken)
	rg.POST("/:id/snooze", h.Snooze)
}

func (h *Handler) List(c *gin.Context) {
	elderID, err := h.resolver.Resolve(c, c.Query("elder_id"))
	if err != nil {
		c.JSON(http.StatusForbidden, gin.H{"error": "elder_access_denied"})
		return
	}
	items, err := h.service.List(c.Request.Context(), elderID)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "medications_read_failed"})
		return
	}
	c.JSON(http.StatusOK, items)
}

func (h *Handler) Create(c *gin.Context) {
	var input Input
	if err := c.ShouldBindJSON(&input); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "invalid_request"})
		return
	}
	elderID, err := h.resolver.Resolve(c, input.ElderID)
	if err != nil {
		c.JSON(http.StatusForbidden, gin.H{"error": "elder_access_denied"})
		return
	}
	item, err := h.service.Create(c.Request.Context(), elderID, input)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "medication_create_failed", "message": err.Error()})
		return
	}
	c.JSON(http.StatusCreated, item)
}

func (h *Handler) Update(c *gin.Context) {
	var input Input
	if err := c.ShouldBindJSON(&input); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "invalid_request"})
		return
	}
	elderID, err := h.resolver.Resolve(c, input.ElderID)
	if err != nil {
		c.JSON(http.StatusForbidden, gin.H{"error": "elder_access_denied"})
		return
	}
	item, err := h.service.Update(c.Request.Context(), c.Param("id"), elderID, input)
	if err != nil {
		writeError(c, "medication_update_failed", err)
		return
	}
	c.JSON(http.StatusOK, item)
}

func (h *Handler) Delete(c *gin.Context) {
	elderID, err := h.resolver.Resolve(c, c.Query("elder_id"))
	if err != nil {
		c.JSON(http.StatusForbidden, gin.H{"error": "elder_access_denied"})
		return
	}
	if err := h.service.Delete(c.Request.Context(), c.Param("id"), elderID); err != nil {
		writeError(c, "medication_delete_failed", err)
		return
	}
	c.Status(http.StatusNoContent)
}

type doseRequest struct {
	ElderID       string `json:"elder_id"`
	ScheduledTime string `json:"scheduled_time" binding:"required"`
	PIN           string `json:"pin"`
}

// MarkTaken accepts the elder's voice or PIN, or a linked caregiver, who is known
// from their own account. A caregiver can so help when voice does not work.
func (h *Handler) MarkTaken(c *gin.Context) {
	request, elderID, ok := h.readDose(c)
	if !ok {
		return
	}
	by := Confirmation{UserID: auth.UserID(c), Method: ConfirmedByCaregiver}
	if auth.Role(c) != "CAREGIVER" {
		if by.Method, ok = h.verifyElder(c, elderID, request.PIN); !ok {
			return
		}
	}
	finishDose(c, h.service.MarkTaken(c.Request.Context(), c.Param("id"), elderID, request.ScheduledTime, by))
}

func (h *Handler) Snooze(c *gin.Context) {
	request, elderID, ok := h.readDose(c)
	if !ok {
		return
	}
	finishDose(c, h.service.Snooze(c.Request.Context(), c.Param("id"), elderID, request.ScheduledTime))
}

// verifyElder returns how the elder was verified, or answers the request.
func (h *Handler) verifyElder(c *gin.Context, elderID, enteredPIN string) (method string, ok bool) {
	if auth.Role(c) != "ELDER" || elderID != auth.UserID(c) {
		c.JSON(http.StatusForbidden, gin.H{"error": "elder_verification_required"})
		return "", false
	}
	if enteredPIN != "" {
		if err := h.pins.Verify(c.Request.Context(), elderID, enteredPIN); err != nil {
			pin.WriteError(c, err)
			return "", false
		}
		return ConfirmedByPIN, true
	}
	if h.grants == nil {
		c.JSON(http.StatusServiceUnavailable, gin.H{"error": "voice_verification_unavailable"})
		return "", false
	}
	if err := h.grants.ConsumeVerificationGrant(
		c.Request.Context(), elderID, markTakenIntent, c.GetHeader("X-Voice-Grant"),
	); err != nil {
		c.JSON(http.StatusForbidden, gin.H{"error": "voice_verification_required"})
		return "", false
	}
	return ConfirmedByVoice, true
}

func (h *Handler) readDose(c *gin.Context) (request doseRequest, elderID string, ok bool) {
	if err := c.ShouldBindJSON(&request); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "invalid_request"})
		return request, "", false
	}
	elderID, err := h.resolver.Resolve(c, request.ElderID)
	if err != nil {
		c.JSON(http.StatusForbidden, gin.H{"error": "elder_access_denied"})
		return request, "", false
	}
	return request, elderID, true
}

func finishDose(c *gin.Context, err error) {
	if err != nil {
		writeError(c, "dose_update_failed", err)
		return
	}
	c.Status(http.StatusNoContent)
}

func writeError(c *gin.Context, code string, err error) {
	status := http.StatusBadRequest
	if errors.Is(err, ErrNotFound) {
		status = http.StatusNotFound
	}
	if errors.Is(err, ErrAlreadyTaken) {
		status = http.StatusConflict
	}
	c.JSON(status, gin.H{"error": code, "message": err.Error()})
}
