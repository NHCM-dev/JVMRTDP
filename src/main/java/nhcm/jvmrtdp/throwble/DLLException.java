package nhcm.jvmrtdp.throwble;

public class DLLException extends RuntimeException
{
    public DLLException(String resourcePath, String reason)
    {
        super("JVMRTDP failed to load native library: \"" + resourcePath + "\", Reason: " + reason);
    }
}
