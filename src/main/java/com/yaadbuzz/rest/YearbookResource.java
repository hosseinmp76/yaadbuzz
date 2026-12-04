package com.yaadbuzz.rest;

import com.yaadbuzz.auth.CurrentUserService;
import com.yaadbuzz.yearbook.YearbookEditorial;
import com.yaadbuzz.yearbook.YearbookEditorialService;
import com.yaadbuzz.yearbook.YearbookEditorialService.EditorView;
import com.yaadbuzz.yearbook.YearbookKeepsakeService;
import com.yaadbuzz.yearbook.YearbookKeepsakeService.Keepsake;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.io.IOException;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.multipart.FileUpload;

@Path("/api/teams/{teamId}/yearbook")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("user")
@Tag(name = "Yearbook")
public class YearbookResource {

    @Inject CurrentUserService currentUserService;
    @Inject YearbookEditorialService editorialService;
    @Inject YearbookKeepsakeService keepsakeService;

    @GET
    @Path("/editorial")
    @Operation(summary = "Load yearbook editorial selections for a team admin")
    public EditorView editorial(@PathParam("teamId") UUID teamId) {
        return editorialService.load(teamId, currentUserService.requireUser());
    }

    @PUT
    @Path("/editorial")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Save yearbook sections, chapters, and editorial selections")
    public EditorView updateEditorial(@PathParam("teamId") UUID teamId, YearbookEditorial request) {
        return editorialService.update(teamId, currentUserService.requireUser(), request);
    }

    @GET
    @Path("/keepsake")
    @Operation(summary = "Load the current member's private keepsake")
    public RestResponse<Keepsake> keepsake(@PathParam("teamId") UUID teamId) {
        return RestResponse.ResponseBuilder.ok(keepsakeService.load(teamId, currentUserService.requireUser()))
                .header("Cache-Control", "private, no-store")
                .build();
    }

    @POST
    @Path("/keepsake/pages")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Operation(summary = "Add a private page to the current member's keepsake")
    public YearbookKeepsakeService.Page addPage(
            @PathParam("teamId") UUID teamId,
            @RestForm String title, @RestForm String body, @RestForm FileUpload photo) throws IOException {
        return keepsakeService.save(teamId, currentUserService.requireUser(), null, title, body, photo, false);
    }

    @PUT
    @Path("/keepsake/pages/{pageId}")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Operation(summary = "Edit a private keepsake page")
    public YearbookKeepsakeService.Page updatePage(
            @PathParam("teamId") UUID teamId, @PathParam("pageId") UUID pageId,
            @RestForm String title, @RestForm String body, @RestForm FileUpload photo,
            @RestForm boolean removePhoto) throws IOException {
        return keepsakeService.save(teamId, currentUserService.requireUser(), pageId, title, body, photo, removePhoto);
    }

    @GET
    @Path("/keepsake/pages/{pageId}/photo")
    @Produces({MediaType.APPLICATION_OCTET_STREAM, "image/jpeg", "image/png", "image/webp", "image/gif"})
    @Operation(summary = "Download the owner-only photo from a private keepsake page")
    public Response photo(@PathParam("teamId") UUID teamId, @PathParam("pageId") UUID pageId) {
        var photo = keepsakeService.photo(teamId, currentUserService.requireUser(), pageId);
        return Response.ok(photo.bytes(), photo.mimeType())
                .header("Cache-Control", "private, no-store")
                .header("X-Content-Type-Options", "nosniff")
                .build();
    }

    @DELETE
    @Path("/keepsake/pages/{pageId}")
    @Operation(summary = "Delete a private keepsake page")
    public void deletePage(@PathParam("teamId") UUID teamId, @PathParam("pageId") UUID pageId) {
        keepsakeService.delete(teamId, currentUserService.requireUser(), pageId);
    }
}
