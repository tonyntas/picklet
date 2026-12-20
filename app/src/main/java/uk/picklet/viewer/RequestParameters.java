package uk.picklet.viewer;

import android.net.Uri;

/** Reads the parameters of a request from the page. */
final class RequestParameters {
    private static final int NO_GENERATION=-1;

    /** A malformed request from the page, answered with 400 and not logged. */
    static final class BadRequest extends Exception {}

    private RequestParameters() {}

    static int integerParameter(Uri request,String name) throws BadRequest {
        String value=request.getQueryParameter(name);
        if(value==null) throw new BadRequest();
        try { return Integer.parseInt(value); }
        catch(NumberFormatException malformed) { throw new BadRequest(); }
    }

    /** Positions are reused by the next set, so a request without its set generation is refused. */
    static Uri localMedia(MediaLibrary library,Uri request) throws BadRequest, MediaLibrary.StaleReference {
        int index=integerParameter(request,"index");
        int generation=request.getQueryParameter("set")==null?NO_GENERATION:integerParameter(request,"set");
        return Uri.parse(library.uriAt(index,generation));
    }
}
