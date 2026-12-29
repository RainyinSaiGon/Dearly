package pin

import (
	"errors"
	"net/http"

	"github.com/dearly/backend/internal/auth"
	"github.com/gin-gonic/gin"
)

type elderResolver interface {
	Resolve(c *gin.Context, requested string) (string, error)
}

type Handler struct {
	service  *Service
	resolver elderResolver
}

func NewHandler(service *Service, resolver elderResolver) *Handler {
	return &Handler{service: service, resolver: resolver}
}

// RegisterRoutes adds the routes to the /users group.
func (h *Handler) RegisterRoutes(rg *gin.RouterGroup) {
	rg.GET("/me/pin", h.Status)
	rg.PUT("/me/pin", h.Set)
	rg.DELETE("/me/elders/:elderID/pin", h.RemoveForElder)
}

func (h *Handler) Status(c *gin.Context) {
	if !requireRole(c, "ELDER") {
		return
	}
	set, err := h.service.IsSet(c.Request.Context(), auth.UserID(c))
	if err != nil {
		WriteError(c, err)
		return
	}
	c.JSON(http.StatusOK, gin.H{"is_set": set})
}

func (h *Handler) Set(c *gin.Context) {
	if !requireRole(c, "ELDER") {
		return
	}
	var request struct {
		PIN        string `json:"pin" binding:"required"`
		CurrentPIN string `json:"current_pin"`
	}
	if err := c.ShouldBindJSON(&request); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "invalid_request"})
		return
	}
	if err := h.service.Set(c.Request.Context(), auth.UserID(c), request.CurrentPIN, request.PIN); err != nil {
		WriteError(c, err)
		return
	}
	c.Status(http.StatusNoContent)
}

// RemoveForElder lets a linked caregiver help an elder who forgot the PIN. It
// gives caregivers no new power, because they can already confirm doses.
func (h *Handler) RemoveForElder(c *gin.Context) {
	if !requireRole(c, "CAREGIVER") {
		return
	}
	elderID, err := h.resolver.Resolve(c, c.Param("elderID"))
	if err != nil {
		c.JSON(http.StatusForbidden, gin.H{"error": "elder_access_denied"})
		return
	}
	if err := h.service.Remove(c.Request.Context(), elderID); err != nil {
		WriteError(c, err)
		return
	}
	c.Status(http.StatusNoContent)
}

func requireRole(c *gin.Context, role string) bool {
	if auth.Role(c) == role {
		return true
	}
	c.JSON(http.StatusForbidden, gin.H{"error": "role_not_allowed"})
	return false
}

// WriteError answers with a status that tells the app what the elder can do.
func WriteError(c *gin.Context, err error) {
	status, code := http.StatusInternalServerError, "pin_unavailable"
	switch {
	case errors.Is(err, ErrInvalidFormat):
		status, code = http.StatusBadRequest, "pin_invalid"
	case errors.Is(err, ErrWrong):
		status, code = http.StatusForbidden, "pin_wrong"
	case errors.Is(err, ErrNotSet):
		status, code = http.StatusPreconditionFailed, "pin_not_set"
	case errors.Is(err, ErrLocked):
		status, code = http.StatusTooManyRequests, "pin_locked"
	}
	c.JSON(status, gin.H{"error": code})
}
