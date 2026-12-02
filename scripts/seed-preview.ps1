param([string]$BaseUrl = 'http://localhost:18080')
$ErrorActionPreference = 'Stop'
function Connect-PreviewUser([string]$Username) {
    $session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
    $csrf = Invoke-RestMethod "$BaseUrl/api/v1/auth/csrf" -WebSession $session
    $null = Invoke-RestMethod "$BaseUrl/api/v1/auth/login" -Method Post -WebSession $session -Headers @{ $csrf.headerName = $csrf.token } -ContentType 'application/x-www-form-urlencoded' -Body @{ username = $Username; password = 'DemoPass123!' }
    $csrf = Invoke-RestMethod "$BaseUrl/api/v1/auth/csrf" -WebSession $session
    return @{ Session = $session; Headers = @{ $csrf.headerName = $csrf.token } }
}
function Write-PreviewAction($Connection, $Claim, [string]$Action, $Body) {
    $headers = @{} + $Connection.Headers
    $headers['If-Match'] = '"' + $Claim.version + '"'
    $headers['Idempotency-Key'] = "preview-v1-$($Claim.id)-$Action"
    Invoke-RestMethod "$BaseUrl/api/v1/claims/$($Claim.id)/$Action" -Method Post -WebSession $Connection.Session -Headers $headers -ContentType 'application/json' -Body ($Body | ConvertTo-Json)
}
$customer = Connect-PreviewUser 'th.claimant'
$manager = Connect-PreviewUser 'th.manager'
$policies = (Invoke-RestMethod "$BaseUrl/api/v1/policies" -WebSession $customer.Session).items
$officers = Invoke-RestMethod "$BaseUrl/api/v1/teams/me/officers" -WebSession $manager.Session
$scenarios = @(
    @{Type='MOTOR';Incident='COLLISION';State='SUBMITTED';Description='Fictional preview: rear bumper damaged while parked outside a shopping centre.'},
    @{Type='PROPERTY';Incident='OTHER';State='UNDER_REVIEW';Description='Fictional preview: a burst pipe caused water damage to the kitchen cabinets.'},
    @{Type='MOTOR';Incident='GLASS';State='INFORMATION_NEEDED';Description='Fictional preview: windscreen cracked after a stone struck the vehicle.'},
    @{Type='PROPERTY';Incident='OTHER';State='SUBMITTED';Description='Fictional preview: roof tiles were damaged during heavy rainfall.'},
    @{Type='MOTOR';Incident='COLLISION';State='UNDER_REVIEW';Description='Fictional preview: minor collision at an intersection; repair assessment available.'},
    @{Type='PROPERTY';Incident='FLOOD';State='INFORMATION_NEEDED';Description='Fictional preview: stormwater entered the ground floor and damaged furniture.'},
    @{Type='MOTOR';Incident='OTHER';State='REJECTED';Description='Fictional preview: request relating to routine vehicle servicing.'}
)
for($i=0;$i -lt $scenarios.Count;$i++) {
    $s=$scenarios[$i];$policy=$policies | Where-Object claimType -eq $s.Type | Select-Object -First 1
    $headers=@{}+$customer.Headers;$headers['Idempotency-Key']="preview-v1-claim-$i"
    $preview=Invoke-RestMethod "$BaseUrl/api/v1/policies/$($policy.id)/document-checklist?incidentType=$($s.Incident)" -WebSession $customer.Session
    $legacyBody=@{policyId=$policy.id;incidentAt='2026-11-28T08:30:00Z';location='Bangkok, Thailand';description=$s.Description}
    $declarations=@($preview.items | Where-Object required | ForEach-Object { [ordered]@{code=$_.code;intent='UPLOAD_LATER'} })
    $body=$legacyBody+@{incidentType=$s.Incident;checklistVersion=$preview.version;documentDeclarations=$declarations}
    try {
        $claim=Invoke-RestMethod "$BaseUrl/api/v1/claims" -Method Post -WebSession $customer.Session -Headers $headers -ContentType 'application/json' -Body ($body | ConvertTo-Json -Depth 6)
    } catch {
        if ([int]$_.Exception.Response.StatusCode -ne 409) { throw }
        # A pre-checklist run stored the original body against this key. Recover its claim ID.
        $creationConflict = $_
        try {
            $claim=Invoke-RestMethod "$BaseUrl/api/v1/claims" -Method Post -WebSession $customer.Session -Headers $headers -ContentType 'application/json' -Body ($legacyBody | ConvertTo-Json)
        } catch {
            throw $creationConflict
        }
    }
    $detail=Invoke-RestMethod "$BaseUrl/api/v1/claims/$($claim.id)" -WebSession $manager.Session
    if($s.State -ne 'SUBMITTED' -and $detail.status -eq 'SUBMITTED') {
        $assigned=$officers | Where-Object id -eq $detail.assigneeId | Select-Object -First 1
        if(-not $assigned){Write-Warning "$($claim.reference) remains queued: no officer available.";continue}
        $officer=Connect-PreviewUser $assigned.displayName
        $detail=Write-PreviewAction $officer $detail 'start-review' @{}
        if($s.State -eq 'INFORMATION_NEEDED'){$detail=Write-PreviewAction $officer $detail 'information-requests' @{question='Please upload photos of the damage and confirm when the incident was first noticed.'}}
        if($s.State -eq 'REJECTED'){$detail=Write-PreviewAction $officer $detail 'reject' @{reason='Fictional assessment: routine servicing is outside the accidental damage cover used in this demonstration.'}}
    }
    Write-Output "$($detail.reference): $($detail.status)"
}
