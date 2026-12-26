import { forward } from "../lib/proxy";

export const config = { runtime: "edge" };

export default function handler(request: Request): Promise<Response> {
  return forward(request, "/member-removed");
}
