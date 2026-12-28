package auth

import "testing"

func TestIdentityUsesEmailOnlyWhenVerified(t *testing.T) {
	tests := []struct {
		name     string
		verified any
		want     string
	}{
		{"verified", true, "lan@example.com"},
		{"unverified", false, ""},
		{"claim missing", nil, ""},
		{"claim is not a boolean", "true", ""},
	}
	for _, test := range tests {
		t.Run(test.name, func(t *testing.T) {
			claims := map[string]interface{}{"email": "lan@example.com", "name": "Lan"}
			if test.verified != nil {
				claims["email_verified"] = test.verified
			}
			if got := identityFromClaims(claims).email; got != test.want {
				t.Fatalf("email = %q, want %q", got, test.want)
			}
		})
	}
}

func TestIdentityName(t *testing.T) {
	tests := []struct {
		name   string
		claims map[string]interface{}
		want   string
	}{
		{"profile name", map[string]interface{}{"name": "Lan", "phone_number": "+84901234567"}, "Lan"},
		{"phone", map[string]interface{}{"phone_number": "+84901234567"}, "+84901234567"},
		{"verified email", map[string]interface{}{"email": "lan@example.com", "email_verified": true}, "lan"},
		{"unverified email", map[string]interface{}{"email": "lan@example.com"}, "Dearly user"},
	}
	for _, test := range tests {
		t.Run(test.name, func(t *testing.T) {
			if got := identityFromClaims(test.claims).name; got != test.want {
				t.Fatalf("name = %q, want %q", got, test.want)
			}
		})
	}
}
